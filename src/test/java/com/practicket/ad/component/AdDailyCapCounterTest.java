package com.practicket.ad.component;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AdDailyCapCounterTest {

    /** 한국 시간 2026-12-20 00:30. UTC 로는 아직 19일이다 */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-19T15:30:00Z"), ZoneOffset.UTC);
    private static final LocalDate KST_TODAY = LocalDate.of(2026, 12, 20);

    private StringRedisTemplate redis;
    private RedisScript<Long> script;
    private AdDailyCapCounter counter;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        script = mock(RedisScript.class);
        counter = new AdDailyCapCounter(redis, script, CLOCK);
    }

    @Test
    void passesKoreanDateKeysAndMidnightToScript() {
        given(redis.execute(eq(script), anyList(), any(Object[].class))).willReturn(1L);

        assertThat(counter.tryAcquire("ADSENSE", 7L, 5)).isTrue();

        verify(redis).execute(script,
                List.of("ad:cap:ADSENSE:20261220:7", "ad:cap-over:ADSENSE:20261220", "ad:cap-denied:ADSENSE:20261220"),
                "5", "7", String.valueOf(Instant.parse("2026-12-20T15:00:00Z").getEpochSecond()), "172800");
    }

    @Test
    void scriptZeroMeansDenied() {
        given(redis.execute(eq(script), anyList(), any(Object[].class))).willReturn(0L);

        assertThat(counter.tryAcquire("ADSENSE", 7L, 5)).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void todayCountsDistinctOverUsersAndDenials() {
        SetOperations<String, String> sets = mock(SetOperations.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        given(redis.opsForSet()).willReturn(sets);
        given(redis.opsForValue()).willReturn(values);
        given(sets.size(AdDailyCapCounter.overUsersKey("ADSENSE", KST_TODAY))).willReturn(87L);

        AdDailyCapCounter.CapStat stat = counter.today("ADSENSE");

        assertThat(stat.users()).isEqualTo(87L);
        assertThat(stat.denied()).isZero();
    }
}
