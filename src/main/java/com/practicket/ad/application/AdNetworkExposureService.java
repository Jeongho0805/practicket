package com.practicket.ad.application;

import com.practicket.ad.component.AdDailyCapCounter;
import com.practicket.ad.component.AdNetworkSettings;
import com.practicket.ad.domain.AdNetworkExposure;
import com.practicket.ad.domain.AdNetworkExposureRepository;
import com.practicket.ad.exception.AdException;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AdNetworkExposureService {

    private static final int MIN_REFILL_GAP_SECONDS = 1;
    private static final int MAX_REFILL_GAP_SECONDS = 86400;
    private static final int MIN_DAILY_CAP = 1;
    private static final int MAX_DAILY_CAP = 1000;

    private final AdNetworkExposureRepository repository;
    private final Environment environment;
    private final AdDailyCapCounter adDailyCapCounter;

    @Transactional(readOnly = true)
    public Map<String, Boolean> currentExposure() {
        Map<String, Boolean> result = new LinkedHashMap<>();
        AdNetworkSettings.LABELS.keySet().forEach(network -> result.put(network, false));

        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            result.replaceAll((network, ignored) -> true);
            return result;
        }
        if (!isEditable()) {
            return result;
        }

        repository.findAll().forEach(setting -> {
            if (result.containsKey(setting.getNetwork())) {
                result.put(setting.getNetwork(), setting.isStageEnabled());
            }
        });
        return result;
    }

    /** 네트워크별 재요청 간격(초). 간격이 없는 네트워크는 빠진다. 노출 스위치와 달리 모든 환경에서 DB 값을 그대로 쓴다 */
    @Transactional(readOnly = true)
    public Map<String, Integer> currentRefillGaps() {
        Map<String, Integer> result = new LinkedHashMap<>();
        repository.findAll().forEach(setting -> {
            if (AdNetworkSettings.LABELS.containsKey(setting.getNetwork()) && setting.getRefillGapSeconds() != null) {
                result.put(setting.getNetwork(), setting.getRefillGapSeconds());
            }
        });
        return result;
    }

    /** 네트워크별 사용자 하루 상한. 상한이 없는 네트워크는 빠진다 */
    @Transactional(readOnly = true)
    public Map<String, Integer> currentDailyCaps() {
        Map<String, Integer> result = new LinkedHashMap<>();
        repository.findAll().forEach(setting -> {
            if (AdNetworkSettings.LABELS.containsKey(setting.getNetwork()) && setting.getDailyCap() != null) {
                result.put(setting.getNetwork(), setting.getDailyCap());
            }
        });
        return result;
    }

    @Transactional(readOnly = true)
    public List<ExposureRow> rows() {
        Map<String, Boolean> exposure = currentExposure();
        Map<String, Integer> gaps = currentRefillGaps();
        Map<String, Integer> caps = currentDailyCaps();
        boolean editable = isEditable();
        return AdNetworkSettings.LABELS.entrySet().stream()
                .map(entry -> {
                    Integer cap = caps.get(entry.getKey());
                    AdDailyCapCounter.CapStat stat = cap == null ? null : adDailyCapCounter.today(entry.getKey());
                    return new ExposureRow(entry.getKey(), entry.getValue(),
                            exposure.getOrDefault(entry.getKey(), false), editable,
                            gaps.get(entry.getKey()), cap, stat);
                })
                .toList();
    }

    @Transactional
    public void toggleStage(String network) {
        if (!isEditable()) {
            throw new AdException("로컬·스테이지 환경에서만 네트워크 노출을 변경할 수 있습니다.");
        }
        if (!AdNetworkSettings.LABELS.containsKey(network)) {
            throw new AdException("지원하지 않는 광고 네트워크입니다.");
        }
        AdNetworkExposure setting = repository.findById(network)
                .orElseGet(() -> new AdNetworkExposure(network, false));
        setting.toggle();
        repository.save(setting);
    }

    /** 값이 null 이면 그 제한을 없앤다. 하나라도 잘못되면 아무것도 저장하지 않는다 */
    @Transactional
    public void updateLimits(Map<String, Limits> limits) {
        limits.forEach(this::validate);
        limits.forEach((network, limit) -> {
            AdNetworkExposure setting = repository.findById(network)
                    .orElseGet(() -> new AdNetworkExposure(network, false));
            setting.updateLimits(limit.refillGapSeconds(), limit.dailyCap());
            repository.save(setting);
        });
    }

    private void validate(String network, Limits limit) {
        if (!AdNetworkSettings.LABELS.containsKey(network)) {
            throw new AdException("지원하지 않는 광고 네트워크입니다.");
        }
        Integer seconds = limit.refillGapSeconds();
        if (seconds != null && (seconds < MIN_REFILL_GAP_SECONDS || seconds > MAX_REFILL_GAP_SECONDS)) {
            throw new AdException("재요청 간격은 " + MIN_REFILL_GAP_SECONDS + "초에서 "
                    + MAX_REFILL_GAP_SECONDS + "초 사이이거나 비워야 합니다.");
        }
        Integer cap = limit.dailyCap();
        if (cap != null && (cap < MIN_DAILY_CAP || cap > MAX_DAILY_CAP)) {
            throw new AdException("하루 상한은 " + MIN_DAILY_CAP + "회에서 "
                    + MAX_DAILY_CAP + "회 사이이거나 비워야 합니다.");
        }
    }

    private boolean isEditable() {
        return !environment.acceptsProfiles(Profiles.of("prod"))
                && environment.acceptsProfiles(Profiles.of("local", "stage"));
    }

    @Getter
    @AllArgsConstructor
    public static class ExposureRow {
        private final String network;
        private final String label;
        private final boolean enabled;
        private final boolean editable;
        /** null 이면 간격 없음 */
        private final Integer refillGapSeconds;
        /** null 이면 상한 없음 */
        private final Integer dailyCap;
        /** 상한이 없으면 null */
        private final AdDailyCapCounter.CapStat todayCap;

        public boolean hasGap() {
            return refillGapSeconds != null;
        }

        public boolean hasCap() {
            return dailyCap != null;
        }
    }

    public record Limits(Integer refillGapSeconds, Integer dailyCap) {
    }
}
