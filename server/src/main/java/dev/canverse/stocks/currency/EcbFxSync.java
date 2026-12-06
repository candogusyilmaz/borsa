package dev.canverse.stocks.currency;

import static dev.canverse.stocks.common.TimingUtils.elapsedMs;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

@Slf4j
@Component
class EcbFxSync {
    private static final String JOB = "ecb_fx_sync";
    private static final String ECB = "http://www.ecb.int/vocabulary/2002-08-01/eurofxref";
    private static final String GESMES = "http://www.gesmes.org/xml/2002-08-01";
    private static final Pattern RATE = Pattern.compile("[0-9]{1,20}(?:\\.[0-9]{1,18})?");
    private static final Pattern CODE = Pattern.compile("[A-Z]{3}");
    private static final int MAX_BYTES = 1024 * 1024;
    private final EcbFxRepository repository;
    private final RestClient http;
    private final URI recentUrl;
    private final String sourceRef;

    EcbFxSync(EcbFxRepository repository, @Value("${app.fx.ecb-recent-url}") URI recentUrl) {
        this.repository = repository;
        this.recentUrl = recentUrl;
        this.sourceRef = recentUrl.getScheme() + "://" + recentUrl.getHost() + recentUrl.getPath();
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(20));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    @Scheduled(cron = "${app.fx.ecb-cron}", zone = EcbPublicationCalendar.ZONE)
    public void synchronize() {
        var now = Instant.now();
        if (!EcbPublicationCalendar.isPublicationDay(now.atZone(ZoneId.of(EcbPublicationCalendar.ZONE)).toLocalDate())) {
            return;
        }
        long start = System.nanoTime();
        try {
            var expected = EcbPublicationCalendar.latestExpected(now);
            var oldest = expected.minusDays(89);
            var body = http.get().uri(recentUrl).exchange((request, response) -> {
                if (!response.getStatusCode().is2xxSuccessful()) {
                    throw new IllegalStateException("ECB HTTP status " + response.getStatusCode().value());
                }
                return response.getBody().readNBytes(MAX_BYTES + 1);
            });
            var retrieved = OffsetDateTime.now(ZoneOffset.UTC);
            var parsed = parse(body, retrieved.atZoneSameInstant(ZoneId.of(EcbPublicationCalendar.ZONE)).toLocalDate());
            parsed.keySet().removeIf(date -> date.isBefore(oldest) || date.isAfter(expected));
            var checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
            var result = repository.insertRecent(parsed, expected, sourceRef, checksum, retrieved);
            long missing = oldest.datesUntil(expected.plusDays(1))
                .filter(EcbPublicationCalendar::isPublicationDay)
                .filter(date -> !parsed.containsKey(date))
                .count();
            var completion = missing == 0 && result.conflicts() == 0 ? log.atInfo() : log.atWarn();
            completion.addKeyValue("event", "scheduled_job_completed")
                .addKeyValue("job", JOB)
                .addKeyValue("expectedFixing", expected)
                .addKeyValue("acceptedCount", result.accepted())
                .addKeyValue("unchangedCount", result.unchanged())
                .addKeyValue("conflictCount", result.conflicts())
                .addKeyValue("unavailableCurrencies", result.unavailableCurrencies())
                .addKeyValue("missingPublicationCount", missing)
                .addKeyValue("durationMs", elapsedMs(start))
                .log("ECB reference-rate sync completed");
        } catch (Exception ex) {
            log.atWarn()
                .addKeyValue("event", "scheduled_job_failed")
                .addKeyValue("job", JOB)
                .addKeyValue("errorType", ex.getClass().getSimpleName())
                .addKeyValue("durationMs", elapsedMs(start))
                .log("ECB reference-rate sync failed");
        }
    }

    static Map<LocalDate, Map<String, BigDecimal>> parse(byte[] body, LocalDate today) throws Exception {
        if (body.length == 0 || body.length > MAX_BYTES) {
            throw new IllegalArgumentException("Invalid ECB XML size");
        }
        var factory = DocumentBuilderFactory.newNSInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var root = factory.newDocumentBuilder().parse(new ByteArrayInputStream(body)).getDocumentElement();
        if (!GESMES.equals(root.getNamespaceURI()) || !"Envelope".equals(root.getLocalName())) {
            throw new IllegalArgumentException("Unexpected ECB XML envelope");
        }
        Element container = null;
        for (Node node = root.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element && ECB.equals(element.getNamespaceURI())) {
                requireCube(element);
                if (container != null) {
                    throw new IllegalArgumentException("Multiple ECB XML data containers");
                }
                container = element;
            }
        }
        if (container == null) {
            throw new IllegalArgumentException("Missing ECB XML data");
        }
        var result = new HashMap<LocalDate, Map<String, BigDecimal>>();
        for (Node node = container.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element day)) {
                continue;
            }
            requireCube(day);
            var date = LocalDate.parse(day.getAttribute("time"));
            var rates = new HashMap<String, BigDecimal>();
            if (date.isAfter(today) || !EcbPublicationCalendar.isPublicationDay(date) || result.putIfAbsent(date, rates) != null) {
                throw new IllegalArgumentException("Invalid ECB fixing date");
            }
            for (Node child = day.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (child instanceof Element element) {
                    requireCube(element);
                    if (element.getFirstChild() != null) {
                        throw new IllegalArgumentException("Unexpected nested ECB rate data");
                    }
                    var code = element.getAttribute("currency");
                    var value = element.getAttribute("rate");
                    if (!CODE.matcher(code).matches() || "EUR".equals(code) || !RATE.matcher(value).matches()) {
                        throw new IllegalArgumentException("Invalid ECB currency or rate");
                    }
                    var rate = new BigDecimal(value);
                    if (rate.signum() <= 0 || rates.putIfAbsent(code, rate) != null) {
                        throw new IllegalArgumentException("Invalid or duplicate ECB rate");
                    }
                }
            }
            if (!rates.containsKey("USD")) {
                throw new IllegalArgumentException("ECB fixing is missing its published USD leg");
            }
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("No ECB fixings");
        }
        return result;
    }

    private static void requireCube(Element element) {
        if (!ECB.equals(element.getNamespaceURI()) || !"Cube".equals(element.getLocalName())) {
            throw new IllegalArgumentException("Unexpected ECB XML element");
        }
    }
}
