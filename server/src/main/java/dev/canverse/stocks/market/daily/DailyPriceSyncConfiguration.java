package dev.canverse.stocks.market.daily;

import java.net.http.HttpClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

@Configuration
class DailyPriceSyncConfiguration {

    @Bean
    DailyPriceCollectorClient dailyPriceCollectorClient(RestClient.Builder restClientBuilder, DailyPriceSyncProperties properties) {
        var httpClient = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(properties.connectTimeout())
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());

        var restClient = restClientBuilder.baseUrl(properties.collectorBaseUrl().toString()).requestFactory(requestFactory).build();

        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(restClient))
            .build()
            .createClient(DailyPriceCollectorClient.class);
    }
}
