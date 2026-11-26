package com.mockora.proxy;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.Collections;
import java.util.List;

@Service
public class ODataProxyService {

    private static final Logger log = LoggerFactory.getLogger(ODataProxyService.class);

    private static final String AUTH_HEADER = "authorization";

    private final RestClient restClient;
    private final String upstreamBaseUrl;

    public ODataProxyService(RestClient.Builder restClientBuilder,
                             @Value("${mockora.upstream.base-url}") String upstreamBaseUrl) {
        this.restClient = restClientBuilder.build();
        this.upstreamBaseUrl = upstreamBaseUrl;
    }

    public ResponseEntity<byte[]> forward(HttpServletRequest request, byte[] body) {
        String upstreamUrl = buildUpstreamUrl(request);
        HttpHeaders headers = copyHeadersExceptAuthorization(request);
        HttpMethod method = HttpMethod.valueOf(request.getMethod());

        log.info("Proxying {} -> {}", method, upstreamUrl);

        return restClient.method(method)
                .uri(upstreamUrl)
                .headers(h -> h.addAll(headers))
                .body(body)
                .retrieve()
                .onStatus(status -> true, (req, res) -> {})
                .toEntity(byte[].class);
    }

    private String buildUpstreamUrl(HttpServletRequest request) {
        String path = request.getRequestURI().replaceFirst("^/odatav4/trippin", "");
        String query = request.getQueryString();
        String base = upstreamBaseUrl.endsWith("/")
                ? upstreamBaseUrl.substring(0, upstreamBaseUrl.length() - 1)
                : upstreamBaseUrl;
        return query != null ? base + path + "?" + query : base + path;
    }

    private HttpHeaders copyHeadersExceptAuthorization(HttpServletRequest request) {
        HttpHeaders headers = new HttpHeaders();
        List<String> names = Collections.list(request.getHeaderNames());
        for (String name : names) {
            if (!AUTH_HEADER.equalsIgnoreCase(name)) {
                headers.addAll(name, Collections.list(request.getHeaders(name)));
            }
        }
        return headers;
    }
}
