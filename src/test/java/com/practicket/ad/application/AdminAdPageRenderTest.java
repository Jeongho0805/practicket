package com.practicket.ad.application;

import com.practicket.ad.admin.AdminNavAdvice;
import com.practicket.ad.component.AdSlotSnapshotStore;
import com.practicket.ad.application.AdminAdStatService.ChartBar;
import com.practicket.ad.application.AdminAdStatService.Dashboard;
import com.practicket.ad.application.AdminAdStatService.Period;
import com.practicket.ad.domain.AdCampaign;
import com.practicket.ad.domain.AdSlot;
import com.practicket.ad.domain.AdSlotRepository;
import com.practicket.ad.domain.AdUnit;
import com.practicket.ad.domain.AdUnitRepository;
import com.practicket.ad.domain.Advertiser;
import com.practicket.ad.domain.AdvertiserRepository;
import com.practicket.ad.domain.BannerStatus;
import com.practicket.ad.domain.CampaignStatus;
import com.practicket.ad.exception.AdException;
import com.practicket.client.domain.ClientRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 어드민 화면이 실제로 렌더되는지 본다.
 *
 * Thymeleaf 오류는 컴파일이 아니라 <b>요청이 들어온 순간</b> 터진다(표현식 오타, 금지된 인라인 등).
 * 어드민은 로그인 가드 뒤에 있어 사람이 눌러보기 전까지 아무도 모르는데,
 * 실제로 그렇게 500이 난 적이 있어 여기서 잡는다.
 *
 * {@link AdminNavAdvice}는 제외한다 — 사이드바 배지 숫자는 다른 기능(공지 등)의 리포지토리까지
 * 끌어와서, 이 테스트가 광고와 무관한 변경에 깨지게 만든다. 템플릿은 배지가 없어도 렌더된다.
 */
@WebMvcTest(
        controllers = {
                AdminDashboardController.class,
                AdminCampaignController.class,
                AdminAdvertiserController.class,
                AdminSlotController.class,
                AdminUnitController.class
        },
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = AdminNavAdvice.class))
@ActiveProfiles("test")
// 애플리케이션에 @EnableJpaAuditing이 걸려 있어 MVC 슬라이스에서도 JPA 매핑 컨텍스트를 요구한다.
@MockBean(JpaMetamodelMappingContext.class)
class AdminAdPageRenderTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 6);
    private static final String ADVERTISER = "웰빙카페지압안마원";
    private static final String CAMPAIGN = "9월 티켓오픈 프로모션";

    @Autowired
    MockMvc mockMvc;

    @MockBean
    AdminAdStatService adminAdStatService;
    @MockBean
    AdminCampaignService adminCampaignService;
    @MockBean
    AdminAdvertiserService adminAdvertiserService;
    @MockBean
    AdminSlotService adminSlotService;
    @MockBean
    AdNetworkExposureService adNetworkExposureService;
    @MockBean
    AdvertiserRepository advertiserRepository;
    @MockBean
    AdSlotRepository adSlotRepository;
    @MockBean
    AdUnitRepository adUnitRepository;
    /** WebConfig 가 요구한다 */
    @MockBean
    ClientRepository clientRepository;
    @MockBean
    AdSlotSnapshotStore adSlotSnapshotStore;

    @BeforeEach
    void setUp() {
        given(adminAdStatService.normalizePeriod(any(), any(), any(), any()))
                .willReturn(new Period(TODAY.minusDays(13), TODAY, 14));
        given(adminAdStatService.getDashboard(any(), any())).willReturn(dashboard());
        given(adminCampaignService.getCampaignRows()).willReturn(List.of(campaignRow()));
        given(adminCampaignService.findDetail(1L)).willReturn(Optional.of(campaignDetail()));
        given(adminCampaignService.blankForm()).willReturn(blankForm());
        given(adminCampaignService.findForm(1L)).willReturn(Optional.of(blankForm()));
        given(adminAdvertiserService.getRows()).willReturn(List.of(advertiserRow()));
        given(adminAdvertiserService.findDetail(1L)).willReturn(Optional.of(advertiserDetail()));
        given(adminSlotService.getGroups()).willReturn(List.of(slotGroup()));
        given(adminSlotService.findForm(1L)).willReturn(Optional.of(new AdminSlotService.SlotForm()));
        given(advertiserRepository.findAllByOrderByNameAsc()).willReturn(List.of(advertiser()));
        given(adSlotRepository.findAll()).willReturn(List.of(slot()));
        given(adUnitRepository.findAllByOrderByNetworkAscNameAsc()).willReturn(List.of(unit()));
        given(adNetworkExposureService.rows()).willReturn(List.of(
                new AdNetworkExposureService.ExposureRow("COUPANG", "쿠팡 파트너스", true, true, null, null, null),
                new AdNetworkExposureService.ExposureRow("ADSENSE", "구글 애드센스", false, true, 5, 5, new com.practicket.ad.component.AdDailyCapCounter.CapStat(87, 312)),
                new AdNetworkExposureService.ExposureRow("ADFIT", "카카오 애드핏", false, true, null, null, null)));
    }

    @Test
    @DisplayName("대시보드가 렌더된다 — 계약 금액과 캠페인 표까지")
    void dashboardRenders() throws Exception {
        mockMvc.perform(get("/admin-hoya/ad"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/ad/dashboard"))
                .andExpect(content().string(containsString("진행중 계약 금액")))
                .andExpect(content().string(containsString("일별 노출 추이")))
                .andExpect(content().string(containsString(CAMPAIGN)));
    }

    @Test
    @DisplayName("광고단위가 빈 슬롯이 있으면 대시보드가 경고한다")
    void dashboardWarnsUnitGap() throws Exception {
        given(adminSlotService.getGroups()).willReturn(List.of(
                new AdminSlotService.SlotGroup("전 페이지 공통", "GLOBAL", List.of(
                        new AdminSlotService.SlotRow(slot(), 0L, "300x600", null, List.of(
                                new AdminSlotService.StepRow(0, "COUPANG", null, null, null, null, true, false)))))));

        mockMvc.perform(get("/admin-hoya/ad"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("광고단위가 비어 있는 슬롯이 있습니다")));
    }

    @Test
    @DisplayName("캠페인 목록이 렌더된다")
    void campaignListRenders() throws Exception {
        mockMvc.perform(get("/admin-hoya/ad/campaigns"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/ad/campaign-list"))
                .andExpect(content().string(containsString(CAMPAIGN)))
                .andExpect(content().string(containsString(ADVERTISER)));
    }

    @Test
    @DisplayName("캠페인 상세가 렌더된다 — 기간 타임라인과 리포트 링크까지")
    void campaignDetailRenders() throws Exception {
        mockMvc.perform(get("/admin-hoya/ad/campaigns/1"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/ad/campaign-detail"))
                .andExpect(content().string(containsString("기간 비교")))
                .andExpect(content().string(containsString("/ad/report/campaign/TOKEN")))
                .andExpect(content().string(containsString("/campaigns/1/delete")))
                .andExpect(content().string(not(containsString(">복사<"))))
                .andExpect(content().string(containsString("creative-load-error")));
    }

    @Test
    @DisplayName("저장이 검증에 걸리면 되돌리지 않고 받은 폼을 그대로 다시 그린다")
    void campaignSaveErrorKeepsInput() throws Exception {
        given(adminCampaignService.save(any())).willThrow(new AdException("배너마다 슬롯을 골라주세요."));

        mockMvc.perform(multipart("/admin-hoya/ad/campaigns")
                        .param("name", "다시 그릴 캠페인")
                        .param("advertiserId", "1")
                        .param("startAt", "2026-09-15").param("endAt", "2026-10-14")
                        .param("banners[0].enabled", "true").param("banners[0].deleted", "false"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/ad/campaign-form"))
                .andExpect(content().string(containsString("배너마다 슬롯을 골라주세요.")))
                .andExpect(content().string(containsString("올렸던 파일은 다시 골라주세요")))
                .andExpect(content().string(containsString("value=\"다시 그릴 캠페인\"")));
    }

    @Test
    @DisplayName("캠페인 삭제는 목록으로 보내고 스냅샷을 새로 만든다")
    void campaignDeleteRedirectsToList() throws Exception {
        mockMvc.perform(post("/admin-hoya/ad/campaigns/1/delete"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin-hoya/ad/campaigns"));
        verify(adminCampaignService).delete(1L);
        verify(adSlotSnapshotStore).refresh();
    }

    @Test
    @DisplayName("캠페인 등록 폼이 렌더된다 — 슬롯 줄 템플릿까지")
    void campaignFormRenders() throws Exception {
        mockMvc.perform(get("/admin-hoya/ad/campaigns/new"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/ad/campaign-form"))
                .andExpect(content().string(containsString("banner-row-template")))
                .andExpect(content().string(containsString("슬롯별 배너")));
    }

    @Test
    @DisplayName("캠페인 수정 폼은 기존 소재를 소재함에 다시 올린다")
    void campaignEditFormIncludesExistingAssets() throws Exception {
        AdminCampaignService.CampaignForm form = blankForm();
        form.setId(1L);
        form.getBanners().get(0).setPcImagePath("/ad-images/existing.png");
        given(adminCampaignService.findForm(1L)).willReturn(Optional.of(form));

        mockMvc.perform(get("/admin-hoya/ad/campaigns/1/edit"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-path=\"/ad-images/existing.png\"")));
    }

    @Test
    @DisplayName("없는 캠페인을 보려 하면 목록으로 돌려보낸다")
    void unknownCampaignRedirects() throws Exception {
        given(adminCampaignService.findDetail(99L)).willReturn(Optional.empty());

        mockMvc.perform(get("/admin-hoya/ad/campaigns/99"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @DisplayName("광고주 목록·상세·폼이 렌더된다")
    void advertiserScreensRender() throws Exception {
        mockMvc.perform(get("/admin-hoya/ad/advertisers"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/ad/advertiser-list"))
                .andExpect(content().string(containsString(ADVERTISER)));

        mockMvc.perform(get("/admin-hoya/ad/advertisers/1"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/ad/advertiser-detail"))
                .andExpect(content().string(containsString("캠페인 이력")));

        mockMvc.perform(get("/admin-hoya/ad/advertisers/new"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/ad/advertiser-form"));
    }

    @Test
    @DisplayName("슬롯 목록·수정 폼이 렌더된다")
    void slotScreensRender() throws Exception {
        mockMvc.perform(get("/admin-hoya/ad/slots"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/ad/slot-list"))
                .andExpect(content().string(containsString("PC_LEFT")));

        mockMvc.perform(get("/admin-hoya/ad/slots/1/edit"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/ad/slot-form"));
    }

    @Test
    @DisplayName("채움 순서의 단위 선택지는 그 단계 네트워크 것만 담고, 단계마다 간격을 보여준다")
    void slotStepsShowOwnNetworkUnitsAndGap() throws Exception {
        AdSlot slot = slot();
        slot.changeFillNetwork("ADSENSE");
        given(adminSlotService.getGroups()).willReturn(List.of(new AdminSlotService.SlotGroup(
                "전 페이지 공통", "GLOBAL", List.of(new AdminSlotService.SlotRow(slot, 0, "300x600", null, List.of(
                new AdminSlotService.StepRow(0, "ADSENSE", null, null, unit(), null, false, false)))))));
        given(adminSlotService.allUnits()).willReturn(List.of(unit(), adfitUnit()));
        given(adNetworkExposureService.currentRefillGaps()).willReturn(java.util.Map.of("ADSENSE", 300));

        mockMvc.perform(get("/admin-hoya/ad/slots"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("action=\"/admin-hoya/ad/slots/1/steps/0\"")))
                .andExpect(content().string(containsString("name=\"pcAdUnitId\"")))
                .andExpect(content().string(not(containsString("name=\"mobileAdUnitId\""))))
                .andExpect(content().string(containsString("자동 · 9697904962")))
                .andExpect(content().string(not(containsString(adfitUnit().getUnitId()))))
                .andExpect(content().string(containsString("300초 간격")))
                .andExpect(content().string(containsString("마지막 단계도 재요청 간격이 있어")))
                .andExpect(content().string(not(containsString("/slots/1/edit"))));
    }

    @Test
    void slotStepPostsBindToService() throws Exception {
        mockMvc.perform(post("/admin-hoya/ad/slots/1/steps/0")
                        .param("network", "ADSENSE")
                        .param("pcAdUnitId", "1").param("mobileAdUnitId", ""))
                .andExpect(redirectedUrl("/admin-hoya/ad/slots"));
        verify(adminSlotService).changeStep(1L, 0, "ADSENSE", 1L, null);

        mockMvc.perform(post("/admin-hoya/ad/slots/1/steps"))
                .andExpect(redirectedUrl("/admin-hoya/ad/slots"));
        verify(adminSlotService).addStep(1L);

        mockMvc.perform(post("/admin-hoya/ad/slots/1/steps/2/move").param("to", "0"))
                .andExpect(redirectedUrl("/admin-hoya/ad/slots"));
        verify(adminSlotService).moveStep(1L, 2, 0);

        mockMvc.perform(post("/admin-hoya/ad/slots/1/steps/1/delete"))
                .andExpect(redirectedUrl("/admin-hoya/ad/slots"));
        verify(adminSlotService).removeStep(1L, 1);
        verify(adSlotSnapshotStore, org.mockito.Mockito.times(4)).refresh();
    }

    @Test
    @DisplayName("슬롯보다 큰 광고단위는 잠그지 않고 이유만 표시한다")
    void slotFormMarksOversizeUnit() throws Exception {
        AdminSlotService.SlotForm form = new AdminSlotService.SlotForm();
        form.setMobileWidth(320);
        form.setMobileHeight(100);
        form.setMobileAdUnitId(2L);

        given(adminSlotService.findForm(1L)).willReturn(Optional.of(form));
        given(adminSlotService.unitOptions(form)).willReturn(List.of(
                new AdminSlotService.UnitOption(unit(), false, false),
                new AdminSlotService.UnitOption(adfitUnit(), false, true)));
        given(adminSlotService.oversizeWarning(form))
                .willReturn("모바일 광고단위가 슬롯보다 큽니다. 저장은 되지만 광고가 잘려 나갑니다.");

        mockMvc.perform(get("/admin-hoya/ad/slots/1/edit"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("슬롯보다 큼")))
                .andExpect(content().string(containsString("저장은 되지만 광고가 잘려 나갑니다")))
                .andExpect(content().string(containsString("class=\"toobig\"")))
                .andExpect(content().string(not(containsString("disabled"))));
    }

    @Test
    @DisplayName("같은 단위 ID 를 다시 등록하면 500 대신 폼 오류로 돌려보낸다")
    void duplicateUnitIsRejectedBeforeDb() throws Exception {
        given(adUnitRepository.findByNetworkAndUnitId("ADSENSE", "9697904962")).willReturn(Optional.of(unit()));

        mockMvc.perform(post("/admin-hoya/ad/units")
                        .param("network", "ADSENSE").param("unitId", "9697904962"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin-hoya/ad/units/new"))
                .andExpect(flash().attribute("error", containsString("이미 등록돼 있습니다")));
        verify(adUnitRepository, never()).save(any());
    }

    @Test
    @DisplayName("애드핏 단위는 규격 없이 저장할 수 없다")
    void adfitUnitRequiresSize() throws Exception {
        given(adUnitRepository.findByNetworkAndUnitId(any(), any())).willReturn(Optional.empty());

        mockMvc.perform(post("/admin-hoya/ad/units")
                        .param("network", "ADFIT").param("unitId", "DAN-NEW"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", containsString("규격이 필요합니다")));

        mockMvc.perform(post("/admin-hoya/ad/units")
                        .param("network", "ADFIT").param("unitId", "DAN-NEW").param("width", "320"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", containsString("함께 넣거나")));
        verify(adUnitRepository, never()).save(any());
    }

    @Test
    @DisplayName("모비센스 단위는 규격과 JSON 추가 설정이 모두 있어야 저장된다")
    void mobsenseUnitRequiresSizeAndJsonExtra() throws Exception {
        given(adUnitRepository.findByNetworkAndUnitId(any(), any())).willReturn(Optional.empty());

        mockMvc.perform(post("/admin-hoya/ad/units")
                        .param("network", "MOBSENSE").param("unitId", "1070053")
                        .param("extra", "{\"frameCode\":\"90\"}"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", containsString("규격이 필요합니다")));

        mockMvc.perform(post("/admin-hoya/ad/units")
                        .param("network", "MOBSENSE").param("unitId", "1070053")
                        .param("width", "300").param("height", "600").param("extra", "frameCode=90"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", containsString("JSON 객체")));
        verify(adUnitRepository, never()).save(any());

        mockMvc.perform(post("/admin-hoya/ad/units")
                        .param("network", "MOBSENSE").param("unitId", "1070053")
                        .param("width", "300").param("height", "600").param("extra", "{\"frameCode\":\"90\"}"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin-hoya/ad/units"));
        verify(adUnitRepository).save(any());
    }

    @Test
    @DisplayName("규격이 빈 기기는 항목이 아니라 한 줄 안내로 알린다")
    void slotFormExplainsMissingSize() throws Exception {
        AdminSlotService.SlotForm form = new AdminSlotService.SlotForm();
        form.setMobileWidth(320);
        form.setMobileHeight(100);

        given(adminSlotService.findForm(1L)).willReturn(Optional.of(form));
        given(adminSlotService.unitOptions(form))
                .willReturn(List.of(new AdminSlotService.UnitOption(unit(), false, false)));

        mockMvc.perform(get("/admin-hoya/ad/slots/1/edit"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("규격이 비어 있어 데스크톱에서는")))
                .andExpect(content().string(not(containsString("규격이 비어 있어 모바일에서는"))));
    }

    @Test
    @DisplayName("제한 값 저장은 모든 네트워크의 간격과 하루 상한을 한 번에 받고 스냅샷을 다시 만든다")
    void limitsSaveUpdatesAllNetworks() throws Exception {
        mockMvc.perform(post("/admin-hoya/ad/units/limits")
                        .param("gap-ADSENSE", "5")
                        .param("cap-ADSENSE", "5")
                        .param("gap-COUPANG", "")
                        .param("gap-ADFIT", "")
                        .param("gap-MOBSENSE", "1"))
                .andExpect(redirectedUrl("/admin-hoya/ad/units"));

        java.util.Map<String, AdNetworkExposureService.Limits> expected = new java.util.HashMap<>();
        expected.put("COUPANG", new AdNetworkExposureService.Limits(null, null));
        expected.put("ADSENSE", new AdNetworkExposureService.Limits(5, 5));
        expected.put("ADFIT", new AdNetworkExposureService.Limits(null, null));
        expected.put("MOBSENSE", new AdNetworkExposureService.Limits(1, null));
        verify(adNetworkExposureService).updateLimits(expected);
        verify(adSlotSnapshotStore).refresh();
    }

    @Test
    @DisplayName("제한 값에 숫자가 아닌 값이 오면 저장하지 않고 오류를 띄운다")
    void limitsSaveRejectsNonNumber() throws Exception {
        mockMvc.perform(post("/admin-hoya/ad/units/limits")
                        .param("gap-ADSENSE", "다섯"))
                .andExpect(redirectedUrl("/admin-hoya/ad/units"))
                .andExpect(flash().attributeExists("error"));
        mockMvc.perform(post("/admin-hoya/ad/units/limits")
                        .param("cap-ADSENSE", "다섯"))
                .andExpect(redirectedUrl("/admin-hoya/ad/units"))
                .andExpect(flash().attributeExists("error"));

        verify(adNetworkExposureService, never()).updateLimits(any());
    }

    @Test
    @DisplayName("광고 설정 목록·폼이 렌더된다")
    void unitScreensRender() throws Exception {
        mockMvc.perform(get("/admin-hoya/ad/units"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/ad/unit-list"))
                .andExpect(content().string(containsString("9697904962")))
                .andExpect(content().string(containsString("쿠팡 파트너스")))
                .andExpect(content().string(containsString("네트워크 설정")))
                .andExpect(content().string(containsString("name=\"gap-ADSENSE\"")))
                .andExpect(content().string(containsString("value=\"5\"")))
                .andExpect(content().string(containsString("카카오 애드핏")))
                .andExpect(content().string(containsString("스테이지 스위치는 실제 네트워크 광고")));

        mockMvc.perform(get("/admin-hoya/ad/units/new"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/ad/unit-form"));
    }

    @Test
    @DisplayName("빈 상태에서도 렌더된다 — 아무것도 팔지 않은 첫 운영 시점")
    void rendersWhenEmpty() throws Exception {
        given(adminCampaignService.getCampaignRows()).willReturn(List.of());
        given(adminAdvertiserService.getRows()).willReturn(List.of());
        given(adminSlotService.getGroups()).willReturn(List.of());
        given(adminAdvertiserService.findDetail(1L)).willReturn(Optional.of(
                new AdminAdvertiserService.AdvertiserDetail(advertiser(), List.of(), 0L, 0L, 0L)));

        mockMvc.perform(get("/admin-hoya/ad")).andExpect(status().isOk());
        mockMvc.perform(get("/admin-hoya/ad/campaigns")).andExpect(status().isOk())
                .andExpect(content().string(containsString("조건에 맞는 캠페인이 없습니다")));
        mockMvc.perform(get("/admin-hoya/ad/advertisers")).andExpect(status().isOk())
                .andExpect(content().string(containsString("등록된 광고주가 없습니다")));
        mockMvc.perform(get("/admin-hoya/ad/advertisers/1")).andExpect(status().isOk());
        mockMvc.perform(get("/admin-hoya/ad/slots")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("구간이 길어 주 단위로 접힌 차트도 렌더된다")
    void rendersWeeklyRolledUpChart() throws Exception {
        given(adminAdStatService.getDashboard(any(), any())).willReturn(weeklyDashboard());

        mockMvc.perform(get("/admin-hoya/ad").param("days", "90"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("주별 노출 추이")));
    }

    // ── 픽스처 ──

    private AdSlot slot() {
        return AdSlot.builder()
                .id(1L).code("PC_LEFT").name("데스크톱 좌측")
                .pcWidth(300).pcHeight(600).format("디스플레이")
                .groupName("전 페이지 공통").groupPath("GLOBAL")
                .sortOrder(1).fillNetwork("COUPANG")
                .enabled(true).createdAt(TODAY.atStartOfDay())
                .build();
    }

    private AdUnit unit() {
        return AdUnit.builder()
                .id(1L).network("ADSENSE").unitId("9697904962").name("애드센스 기본")
                .createdAt(TODAY.atStartOfDay())
                .build();
    }

    private AdUnit adfitUnit() {
        return AdUnit.builder()
                .id(2L).network("ADFIT").unitId("DAN-BicR0BE99mzbLjlm").name("PC 세로형")
                .width(160).height(600).createdAt(TODAY.atStartOfDay())
                .build();
    }

    private Advertiser advertiser() {
        return Advertiser.builder()
                .id(1L).name(ADVERTISER).manager("김담당").createdAt(TODAY.atStartOfDay())
                .build();
    }

    private AdCampaign campaign() {
        return AdCampaign.builder()
                .id(1L).advertiserId(1L).name(CAMPAIGN)
                .startAt(TODAY.minusDays(5)).endAt(TODAY.plusDays(25))
                .amount(1_500_000L).reportToken("TOKEN").memo("메모")
                .createdAt(TODAY.atStartOfDay())
                .build();
    }

    private AdminCampaignService.CampaignRow campaignRow() {
        return new AdminCampaignService.CampaignRow(1L, CAMPAIGN, ADVERTISER,
                TODAY.minusDays(5), TODAY.plusDays(25), 1_500_000L, CampaignStatus.LIVE,
                2, "데스크톱 좌측 · 모바일 상단", 1L, 1200L, 15L, 1.25, 25L);
    }

    private AdminCampaignService.BannerRow bannerRow() {
        return new AdminCampaignService.BannerRow(11L, "PC_LEFT", "데스크톱 좌측",
                "/ad-images/pc.png", null, "300x600", null,
                TODAY.minusDays(5), TODAY.plusDays(25), false, 31L, true, BannerStatus.LIVE,
                1200L, 15L, 1.25, 0.0, 100.0, List.of("겹치는 캠페인"));
    }

    private AdminCampaignService.CampaignDetail campaignDetail() {
        return new AdminCampaignService.CampaignDetail(campaign(), advertiser(), CampaignStatus.LIVE,
                List.of(bannerRow()), 1200L, 15L, 1.25, 0, 0L, 0L, 25L, 16.0);
    }

    private AdminCampaignService.CampaignForm blankForm() {
        AdminCampaignService.CampaignForm form = new AdminCampaignService.CampaignForm();
        form.setStartAt(TODAY);
        form.setEndAt(TODAY.plusDays(30));
        form.setAmount(0L);
        form.setAdvertiserId(1L);
        form.getBanners().add(new AdminCampaignService.BannerForm());
        return form;
    }

    private AdminAdvertiserService.AdvertiserRow advertiserRow() {
        return new AdminAdvertiserService.AdvertiserRow(advertiser(), 2, 1L, 2_400_000L,
                1200L, 15L, 1.25, TODAY.minusDays(30), TODAY.plusDays(25));
    }

    private AdminAdvertiserService.AdvertiserDetail advertiserDetail() {
        return new AdminAdvertiserService.AdvertiserDetail(advertiser(),
                List.of(new AdminAdvertiserService.CampaignHistory(campaign(), CampaignStatus.LIVE, 2, "데스크톱 좌측", 1200L, 15L, 1.25)),
                1_500_000L, 1200L, 15L);
    }

    private AdminSlotService.SlotGroup slotGroup() {
        return new AdminSlotService.SlotGroup("전 페이지 공통", "GLOBAL", List.of(
                new AdminSlotService.SlotRow(slot(), 1L, "300x600", null, List.of(
                        new AdminSlotService.StepRow(0, "COUPANG", null, null, unit(), null, false, false)))));
    }

    private Dashboard dashboard() {
        return new Dashboard(
                TODAY.minusDays(13), TODAY, 14,
                1200L, 15L, 1.25,
                12.4, -3.1, 0.05,
                TODAY.minusDays(27), TODAY.minusDays(14),
                List.of(new ChartBar(TODAY.minusDays(1), TODAY.minusDays(1), 500L, 6L, 60),
                        new ChartBar(TODAY, TODAY, 700L, 9L, 100)),
                false);
    }

    private Dashboard weeklyDashboard() {
        return new Dashboard(
                TODAY.minusDays(89), TODAY, 90,
                9000L, 120L, 1.33,
                5.0, 5.0, 0.0,
                TODAY.minusDays(179), TODAY.minusDays(90),
                List.of(new ChartBar(TODAY.minusDays(13), TODAY.minusDays(7), 4000L, 50L, 80),
                        new ChartBar(TODAY.minusDays(6), TODAY, 5000L, 70L, 100)),
                true);
    }
}
