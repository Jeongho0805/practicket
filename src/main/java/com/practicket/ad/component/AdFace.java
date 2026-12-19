package com.practicket.ad.component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 한 자리를 기기 하나가 볼 때의 결과. 자리는 데스크톱과 모바일에서 서로 다른 결과를 낼 수 있다
 * (판 배너가 데스크톱 그림만 가진 경우 등).
 */
@Getter
@AllArgsConstructor
public class AdFace {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final AdFace NONE = new AdFace(false, false, false, false,
            null, null, null, null, null, null, null, null, null, null, false, List.of());
    private static final AdFace EMPTY = new AdFace(false, false, false, true,
            null, null, null, null, null, null, null, null, null, null, false, List.of());

    private final boolean banner;
    private final boolean fill;
    /** 채울 자리는 맞지만 지금 프로파일에서는 네트워크 코드를 안 내보낸다 */
    private final boolean fillEnabled;
    /** 규격은 있는데 배너도 채울 단위도 없다. 자리는 비운 채 크기를 지킨다 */
    private final boolean empty;

    private final Long bannerId;
    private final String advertiserName;
    private final String imagePath;

    private final String network;
    private final String unitId;
    /** 네트워크 계정 값. 애드센스는 client, 쿠팡은 trackingCode */
    private final String account;
    private final String template;
    private final String size;
    /** 네트워크 전용 값(JSON). 모비센스만 있다 */
    private final String extra;

    /** 같은 탭에서 이 네트워크를 다시 부르기까지 비울 초. null 이면 제한 없음 */
    private final Integer refillGapSeconds;
    /** 하루 상한이 걸린 네트워크. 브라우저가 채우기 전에 서버에 허용 여부를 묻는다 */
    private final boolean capped;
    /** 채움 순서 2단계부터. 앞 단계가 간격에 걸리면 브라우저가 차례로 내려가며 고른다 */
    private final List<AdFace> fallbacks;

    /** 이 기기 규격이 없는 자리. 화면에서 아예 빠진다 */
    public static AdFace none() {
        return NONE;
    }

    public static AdFace empty() {
        return EMPTY;
    }

    public static AdFace banner(Long bannerId, String advertiserName, String imagePath) {
        return new AdFace(true, false, false, false, bannerId, advertiserName, imagePath,
                null, null, null, null, null, null, null, false, List.of());
    }

    public static AdFace fill(boolean enabled, AdSlotSnapshot.Unit unit,
                              String account, String template) {
        return fill(enabled, unit, account, template, null, List.of());
    }

    public static AdFace fill(boolean enabled, AdSlotSnapshot.Unit unit, String account, String template,
                              Integer refillGapSeconds, List<AdFace> fallbacks) {
        return fill(enabled, unit, account, template, refillGapSeconds, false, fallbacks);
    }

    public static AdFace fill(boolean enabled, AdSlotSnapshot.Unit unit, String account, String template,
                              Integer refillGapSeconds, boolean capped, List<AdFace> fallbacks) {
        return new AdFace(false, true, enabled, false, null, null, null,
                unit.network(), unit.unitId(), account, template, sizeOf(unit), unit.extra(),
                refillGapSeconds, capped, fallbacks.stream().filter(AdFace::isFillEnabled).toList());
    }

    public boolean hasFallbacks() {
        return !fallbacks.isEmpty();
    }

    /** 브라우저가 읽을 2단계부터의 목록. 키 이름은 1단계의 data-* 이름과 맞춘다 */
    public String getFallbackJson() {
        if (fallbacks.isEmpty()) {
            return null;
        }
        List<Map<String, Object>> steps = fallbacks.stream().map(face -> {
            Map<String, Object> step = new LinkedHashMap<>();
            step.put("network", face.network);
            step.put("unit", face.unitId);
            step.put("account", face.account);
            step.put("template", face.template);
            step.put("size", face.size);
            step.put("extra", face.extra);
            step.put("gapSeconds", face.refillGapSeconds);
            if (face.capped) {
                step.put("capped", "1");
            }
            return step;
        }).toList();
        try {
            return JSON.writeValueAsString(steps);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 규격을 코드에 박아야 하는 네트워크(애드핏)만 값이 있다. 반응형이면 빈 값이다 */
    private static String sizeOf(AdSlotSnapshot.Unit unit) {
        if (unit.width() == null || unit.height() == null) {
            return null;
        }
        return unit.width() + "x" + unit.height();
    }
}
