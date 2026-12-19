package com.practicket.ad.application;

import com.practicket.ad.component.AdDailyCapCounter;
import com.practicket.ad.domain.AdNetworkExposure;
import com.practicket.ad.domain.AdNetworkExposureRepository;
import com.practicket.ad.exception.AdException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class AdNetworkExposureServiceTest {

    @ParameterizedTest
    @ValueSource(strings = {"stage", "local"})
    void editableEnvironmentsUseNetworkFlags(String profile) {
        AdNetworkExposureRepository repository = mock(AdNetworkExposureRepository.class);
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profile);
        given(repository.findAll()).willReturn(List.of(
                new AdNetworkExposure("COUPANG", true),
                new AdNetworkExposure("ADSENSE", false),
                new AdNetworkExposure("ADFIT", true)));

        AdNetworkExposureService service = new AdNetworkExposureService(repository, environment, mock(AdDailyCapCounter.class));

        assertThat(service.currentExposure())
                .containsEntry("COUPANG", true)
                .containsEntry("ADSENSE", false)
                .containsEntry("ADFIT", true);
        assertThat(service.rows()).allMatch(AdNetworkExposureService.ExposureRow::isEditable);
    }

    @Test
    void productionIsAlwaysEnabledAndUnknownEnvironmentIsDisabled() {
        AdNetworkExposureRepository repository = mock(AdNetworkExposureRepository.class);
        MockEnvironment production = new MockEnvironment();
        production.setActiveProfiles("prod");
        MockEnvironment local = new MockEnvironment();
        local.setActiveProfiles("test");

        assertThat(new AdNetworkExposureService(repository, production, mock(AdDailyCapCounter.class)).currentExposure().values())
                .containsOnly(true);
        assertThat(new AdNetworkExposureService(repository, local, mock(AdDailyCapCounter.class)).currentExposure().values())
                .containsOnly(false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"stage", "local"})
    void editableEnvironmentsCanToggleOneNetwork(String profile) {
        AdNetworkExposureRepository repository = mock(AdNetworkExposureRepository.class);
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profile);
        AdNetworkExposure setting = new AdNetworkExposure("ADSENSE", false);
        given(repository.findById("ADSENSE")).willReturn(Optional.of(setting));

        new AdNetworkExposureService(repository, environment, mock(AdDailyCapCounter.class)).toggleStage("ADSENSE");

        assertThat(setting.isStageEnabled()).isTrue();
        verify(repository).save(setting);
    }

    @Test
    void refillGapsAreReadInEveryEnvironmentAndSkipNetworksWithoutOne() {
        AdNetworkExposureRepository repository = mock(AdNetworkExposureRepository.class);
        MockEnvironment production = new MockEnvironment();
        production.setActiveProfiles("prod");
        given(repository.findAll()).willReturn(List.of(
                new AdNetworkExposure("ADSENSE", false, 5, 3),
                new AdNetworkExposure("COUPANG", true, null, null)));

        AdNetworkExposureService service = new AdNetworkExposureService(repository, production, mock(AdDailyCapCounter.class));

        assertThat(service.currentRefillGaps()).containsExactly(Map.entry("ADSENSE", 5));
        assertThat(service.currentDailyCaps()).containsExactly(Map.entry("ADSENSE", 3));
    }

    @Test
    void updateLimitsRejectsBadValuesBeforeSavingAnything() {
        AdNetworkExposureRepository repository = mock(AdNetworkExposureRepository.class);
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        AdNetworkExposureService service = new AdNetworkExposureService(repository, environment, mock(AdDailyCapCounter.class));

        assertThatThrownBy(() -> service.updateLimits(Map.of("ADSENSE", gap(0))))
                .isInstanceOf(AdException.class);
        assertThatThrownBy(() -> service.updateLimits(Map.of("ADSENSE", gap(86401))))
                .isInstanceOf(AdException.class);
        assertThatThrownBy(() -> service.updateLimits(Map.of("ADSENSE", new AdNetworkExposureService.Limits(null, 0))))
                .isInstanceOf(AdException.class);
        assertThatThrownBy(() -> service.updateLimits(Map.of("ADSENSE", new AdNetworkExposureService.Limits(null, 1001))))
                .isInstanceOf(AdException.class);
        assertThatThrownBy(() -> service.updateLimits(Map.of("DABLE", gap(5))))
                .isInstanceOf(AdException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void updateLimitsWritesEachNetworkEvenInProduction() {
        AdNetworkExposureRepository repository = mock(AdNetworkExposureRepository.class);
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        AdNetworkExposure adsense = new AdNetworkExposure("ADSENSE", false);
        given(repository.findById("ADSENSE")).willReturn(Optional.of(adsense));
        given(repository.findById("COUPANG")).willReturn(Optional.empty());
        Map<String, AdNetworkExposureService.Limits> limits = new java.util.LinkedHashMap<>();
        limits.put("ADSENSE", new AdNetworkExposureService.Limits(5, 3));
        limits.put("COUPANG", new AdNetworkExposureService.Limits(null, null));

        new AdNetworkExposureService(repository, environment, mock(AdDailyCapCounter.class)).updateLimits(limits);

        assertThat(adsense.getRefillGapSeconds()).isEqualTo(5);
        assertThat(adsense.getDailyCap()).isEqualTo(3);
        verify(repository, times(2)).save(any());
    }

    @Test
    void productionWinsWhenLocalAndStageProfilesAreAlsoActive() {
        AdNetworkExposureRepository repository = mock(AdNetworkExposureRepository.class);
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod", "local", "stage");

        assertThat(new AdNetworkExposureService(repository, environment, mock(AdDailyCapCounter.class)).rows())
                .noneMatch(AdNetworkExposureService.ExposureRow::isEditable);

        assertThatThrownBy(() -> new AdNetworkExposureService(repository, environment, mock(AdDailyCapCounter.class)).toggleStage("COUPANG"))
                .isInstanceOf(AdException.class);
    }

    private static AdNetworkExposureService.Limits gap(Integer seconds) {
        return new AdNetworkExposureService.Limits(seconds, null);
    }
}
