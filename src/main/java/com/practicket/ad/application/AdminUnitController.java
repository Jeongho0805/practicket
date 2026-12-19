package com.practicket.ad.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.practicket.ad.component.AdNetworkSettings;
import com.practicket.ad.component.AdSlotSnapshotStore;
import com.practicket.ad.domain.AdSlotRepository;
import com.practicket.ad.domain.AdUnit;
import com.practicket.ad.domain.AdUnitRepository;
import com.practicket.ad.exception.AdException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.propertyeditors.StringTrimmerEditor;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 광고 설정 — 네트워크가 발급한 광고단위를 등록해 둔다. 슬롯이 팔리지 않았을 때 이 중 하나가 들어간다.
 *
 * 계정 값(쿠팡 trackingCode, 애드센스 client)은 여기 없다. 사이트에 하나뿐이고 바뀌지 않아
 * {@link AdNetworkSettings} 가 설정에서 읽는다.
 */
@Controller
@RequestMapping("/admin-hoya/ad/units")
@RequiredArgsConstructor
public class AdminUnitController {

    private final AdUnitRepository adUnitRepository;
    private final AdSlotRepository adSlotRepository;
    private final AdNetworkExposureService adNetworkExposureService;
    private final AdSlotSnapshotStore adSlotSnapshotStore;
    private final ObjectMapper objectMapper;

    @InitBinder
    void trimEmptyToNull(WebDataBinder binder) {
        binder.registerCustomEditor(String.class, new StringTrimmerEditor(true));
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("units", adUnitRepository.findAllByOrderByNetworkAscNameAsc());
        model.addAttribute("networks", networks());
        model.addAttribute("networkLabels", AdNetworkSettings.LABELS);
        model.addAttribute("exposureRows", adNetworkExposureService.rows());
        return "admin/ad/unit-list";
    }

    @PostMapping("/exposure/{network}/toggle")
    public String toggleExposure(@PathVariable String network, RedirectAttributes redirectAttributes) {
        try {
            adNetworkExposureService.toggleStage(network);
            adSlotSnapshotStore.refresh();
        } catch (AdException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin-hoya/ad/units";
    }

    /** 모든 네트워크 제한을 한 폼으로 받는다. 이름은 gap-{네트워크}, cap-{네트워크} */
    @PostMapping("/limits")
    public String saveLimits(@RequestParam Map<String, String> params, RedirectAttributes redirectAttributes) {
        Map<String, AdNetworkExposureService.Limits> limits = new LinkedHashMap<>();
        try {
            for (String network : networks()) {
                limits.put(network, new AdNetworkExposureService.Limits(
                        parseNumber(params.get("gap-" + network), "재요청 간격은 초 단위 숫자여야 합니다."),
                        parseNumber(params.get("cap-" + network), "하루 상한은 횟수 숫자여야 합니다.")));
            }
            adNetworkExposureService.updateLimits(limits);
            adSlotSnapshotStore.refresh();
        } catch (AdException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin-hoya/ad/units";
    }

    private Integer parseNumber(String raw, String errorMessage) {
        String value = blankToNull(raw);
        if (value == null) {
            return null;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            throw new AdException(errorMessage);
        }
    }

    private String blankToNull(String raw) {
        return raw == null || raw.isBlank() ? null : raw.trim();
    }

    @GetMapping("/new")
    public String newForm(Model model) {
        model.addAttribute("unit", null);
        model.addAttribute("networks", networks());
        model.addAttribute("networkLabels", AdNetworkSettings.LABELS);
        return "admin/ad/unit-form";
    }

    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable Long id, Model model) {
        return adUnitRepository.findById(id)
                .map(unit -> {
                    model.addAttribute("unit", unit);
                    model.addAttribute("networks", networks());
                    model.addAttribute("networkLabels", AdNetworkSettings.LABELS);
                    return "admin/ad/unit-form";
                })
                .orElse("redirect:/admin-hoya/ad/units");
    }

    @PostMapping
    @Transactional
    public String save(@RequestParam(required = false) Long id,
                       @RequestParam String network,
                       @RequestParam String unitId,
                       @RequestParam(required = false) String name,
                       @RequestParam(required = false) Integer width,
                       @RequestParam(required = false) Integer height,
                       @RequestParam(required = false) String extra,
                       RedirectAttributes redirectAttributes) {
        try {
            String networkExtra = AdNetworkSettings.MOBSENSE.equals(network) ? extra : null;
            validate(id, network, unitId, width, height, networkExtra);
            if (id == null) {
                adUnitRepository.save(AdUnit.builder()
                        .network(network).unitId(unitId).name(name)
                        .width(width).height(height).extra(networkExtra)
                        .build());
            } else {
                update(id, network, unitId, name, width, height, networkExtra);
            }
            adSlotSnapshotStore.refresh();
        } catch (AdException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return id == null ? "redirect:/admin-hoya/ad/units/new"
                    : "redirect:/admin-hoya/ad/units/" + id + "/edit";
        }
        return "redirect:/admin-hoya/ad/units";
    }

    /** 슬롯이 직접 고른 단위는 지우지 않는다. 지우면 그 슬롯이 조용히 비어 버린다 */
    @PostMapping("/{id}/delete")
    @Transactional
    public String delete(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        boolean used = adSlotRepository.findAll().stream()
                .anyMatch(slot -> id.equals(slot.getPcAdUnitId()) || id.equals(slot.getMobileAdUnitId()));
        if (used) {
            redirectAttributes.addFlashAttribute("error", "슬롯이 직접 지정해 쓰고 있어 삭제할 수 없습니다.");
            return "redirect:/admin-hoya/ad/units";
        }
        adUnitRepository.deleteById(id);
        adSlotSnapshotStore.refresh();
        return "redirect:/admin-hoya/ad/units";
    }

    /** 유니크 제약에 걸리기 전에 여기서 막는다. DB 까지 가면 500 화면이 뜬다 */
    private void validate(Long id, String network, String unitId, Integer width, Integer height, String extra) {
        if (!networks().contains(network)) {
            throw new AdException("네트워크를 골라주세요.");
        }
        if (unitId == null || unitId.isBlank()) {
            throw new AdException("단위 ID 를 입력해주세요.");
        }
        adUnitRepository.findByNetworkAndUnitId(network, unitId)
                .filter(found -> !found.getId().equals(id))
                .ifPresent(found -> {
                    throw new AdException("같은 단위 ID " + unitId + " 가 이미 등록돼 있습니다.");
                });
        if ((width == null) != (height == null)) {
            throw new AdException("규격은 가로·세로를 함께 넣거나 둘 다 비워주세요.");
        }
        if (fixedSize(network) && width == null) {
            throw new AdException("애드핏·모비센스 단위는 규격이 필요합니다.");
        }
        if (AdNetworkSettings.MOBSENSE.equals(network) && !isJsonObject(extra)) {
            throw new AdException("모비센스 단위는 추가 설정을 JSON 객체 한 줄로 넣어야 합니다.");
        }
    }

    private boolean fixedSize(String network) {
        return AdNetworkSettings.ADFIT.equals(network) || AdNetworkSettings.MOBSENSE.equals(network);
    }

    private boolean isJsonObject(String raw) {
        if (raw == null) {
            return false;
        }
        try {
            JsonNode node = objectMapper.readTree(raw);
            return node != null && node.isObject();
        } catch (Exception e) {
            return false;
        }
    }

    private AdUnit update(Long id, String network, String unitId, String name,
                          Integer width, Integer height, String extra) {
        AdUnit unit = adUnitRepository.findById(id)
                .orElseThrow(() -> new AdException("존재하지 않는 광고단위입니다."));
        unit.update(network, unitId, width, height, name, extra);
        return unit;
    }

    private List<String> networks() {
        return List.of(AdNetworkSettings.COUPANG, AdNetworkSettings.ADSENSE,
                AdNetworkSettings.ADFIT, AdNetworkSettings.MOBSENSE);
    }
}
