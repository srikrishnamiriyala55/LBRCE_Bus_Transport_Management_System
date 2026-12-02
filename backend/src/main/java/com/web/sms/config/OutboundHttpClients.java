package com.web.sms.config;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import java.time.Duration;

/** Explicit deadlines also apply to HTTPS email; SMTP timeout properties do not. */
public final class OutboundHttpClients {
    private OutboundHttpClients() {}
    public static RestClient create(String baseUrl,int connectMs,int readMs){
        if(connectMs<1||readMs<1)throw new IllegalArgumentException("HTTP timeouts must be positive");
        var factory=new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(connectMs));factory.setReadTimeout(Duration.ofMillis(readMs));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }
}
