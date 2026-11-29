package dev.canverse.stocks.investment.trade;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.deser.std.StdScalarDeserializer;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record CreateTradeRequest(@NotNull Trade.Type type, @NotNull @Pattern(regexp = "[1-9][0-9]{0,18}") String assetId,
    @NotNull String currencyCode, @NotNull @Pattern(regexp = DECIMAL) @JsonDeserialize(using = ExactDecimal.class) String quantity,
    @NotNull @Pattern(regexp = DECIMAL) @JsonDeserialize(using = ExactDecimal.class) String price, @PositiveOrZero BigDecimal commission,
    @NotNull Instant executedAt, String notes, List<String> tags) {

    static final String DECIMAL = "[0-9]{1,20}(?:\\.[0-9]{1,18})?";

    static final class ExactDecimal extends StdScalarDeserializer<String> {
        ExactDecimal() {
            super(String.class);
        }

        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            return parser.hasToken(JsonToken.VALUE_STRING)
                ? parser.getText()
                : (String) context.handleUnexpectedToken(String.class, parser);
        }
    }
}
