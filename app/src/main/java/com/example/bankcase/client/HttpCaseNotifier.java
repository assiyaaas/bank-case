package com.example.bankcase.client;

import com.example.bankcase.domain.CaseId;
import com.example.bankcase.domain.CaseNotifier;
import com.example.bankcase.domain.CaseStatus;
import com.example.bankcase.domain.DownstreamRejected;
import com.example.bankcase.domain.DownstreamUnavailable;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;

@Component
public class HttpCaseNotifier implements CaseNotifier {

    private final RestClient client;

    public HttpCaseNotifier(RestClient downstreamClient) {
        this.client = downstreamClient;
    }

    @Override
    public void caseMoved(CaseId id, CaseStatus newStatus) {
        try {
            client.post()
                    .uri("/notifications")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("caseId", id.value().toString(), "status", newStatus.toString()))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw map(e.getStatusCode().value());
        } catch (ResourceAccessException e) {
            throw new DownstreamUnavailable("downstream timeout");
        }
    }

    static RuntimeException map(int status) {
        if (status == 429 || status >= 500) {
            return new DownstreamUnavailable("downstream " + status);
        }
        return new DownstreamRejected("downstream " + status);
    }
}
