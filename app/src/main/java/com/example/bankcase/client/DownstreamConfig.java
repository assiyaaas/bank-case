package com.example.bankcase.client;

import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class DownstreamConfig {

    @Bean
    RestClient downstreamClient(RestClient.Builder builder, DownstreamProperties props) {
        return downstream(builder, props);
    }

    static RestClient downstream(RestClient.Builder builder, DownstreamProperties props) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(props.timeout());
        factory.setReadTimeout(props.timeout());
        return builder
                .baseUrl(props.baseUrl().toString())
                .requestFactory(factory)
                .requestInterceptor((req, body, exec) -> {
                    String id = MDC.get("correlationId");
                    if (id != null) {
                        req.getHeaders().set("X-Correlation-Id", id);
                    }
                    return exec.execute(req, body);
                })
                .build();
    }
}
