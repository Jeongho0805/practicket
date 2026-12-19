package com.practicket.ad.application;

import com.practicket.ad.component.AdDailyCapCounter;
import com.practicket.ad.component.AdSlotSnapshotStore;
import com.practicket.ad.component.AdTrafficFilter;
import com.practicket.client.domain.ClientRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 하루 상한이 걸린 네트워크를 채우기 직전에 브라우저(/js/ad-fill.js)가 허용 여부를 묻는다.
 * 경로에 'ad' 를 넣지 않는 이유는 AdMetricsController 와 같다.
 *
 * 토큰이 없거나 틀렸거나 상한이 없으면 허용한다. 판정을 못 하는 경우에 광고를 막지 않는다.
 */
@RestController
@RequiredArgsConstructor
public class AdDailyCapController {

    private static final String TOKEN_PREFIX = "Bearer ";

    private final AdSlotSnapshotStore adSlotSnapshotStore;
    private final AdDailyCapCounter adDailyCapCounter;
    private final ClientRepository clientRepository;
    private final AdTrafficFilter adTrafficFilter;

    @PostMapping("/metrics/quota/{network}")
    public Map<String, Boolean> check(@PathVariable String network, HttpServletRequest request) {
        return Map.of("allowed", isAllowed(network, request));
    }

    private boolean isAllowed(String network, HttpServletRequest request) {
        if (adTrafficFilter.isExcluded(request)) {
            return true;
        }
        Integer cap = adSlotSnapshotStore.get().dailyCapOf(network);
        if (cap == null) {
            return true;
        }
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith(TOKEN_PREFIX)) {
            return true;
        }
        return clientRepository.findByToken(header.substring(TOKEN_PREFIX.length()))
                .map(client -> adDailyCapCounter.tryAcquire(network, client.getId(), cap))
                .orElse(true);
    }
}
