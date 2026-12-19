package com.practicket.ad.component;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 네트워크 하루 상한. 사용자(client)마다 오늘 허용한 횟수를 Redis 에서 센다.
 * 판정과 기록은 Lua 스크립트 하나로 처리한다(redis/script/ad-daily-cap.lua).
 */
@Component
public class AdDailyCapCounter {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final long STAT_TTL_SECONDS = Duration.ofDays(2).toSeconds();

    private final StringRedisTemplate stringRedisTemplate;
    private final RedisScript<Long> script;
    private final Clock clock;

    @Autowired
    public AdDailyCapCounter(StringRedisTemplate stringRedisTemplate,
                             @Value("classpath:redis/script/ad-daily-cap.lua") Resource scriptResource) {
        this(stringRedisTemplate, scriptOf(scriptResource), Clock.systemUTC());
    }

    AdDailyCapCounter(StringRedisTemplate stringRedisTemplate, RedisScript<Long> script, Clock clock) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.script = script;
        this.clock = clock;
    }

    /** 허용하면 true. 거부한 요청은 허용 횟수에 더하지 않는다 */
    public boolean tryAcquire(String network, Long clientId, int cap) {
        LocalDate today = LocalDate.now(clock.withZone(KST));
        long midnight = today.plusDays(1).atStartOfDay(KST).toEpochSecond();
        Long allowed = stringRedisTemplate.execute(script,
                List.of(userKey(network, today, clientId), overUsersKey(network, today), deniedKey(network, today)),
                String.valueOf(cap), String.valueOf(clientId), String.valueOf(midnight),
                String.valueOf(STAT_TTL_SECONDS));
        return allowed == null || allowed == 1L;
    }

    public CapStat today(String network) {
        LocalDate today = LocalDate.now(clock.withZone(KST));
        Long users = stringRedisTemplate.opsForSet().size(overUsersKey(network, today));
        String denied = stringRedisTemplate.opsForValue().get(deniedKey(network, today));
        return new CapStat(users == null ? 0L : users, denied == null ? 0L : Long.parseLong(denied));
    }

    static String userKey(String network, LocalDate date, Long clientId) {
        return "ad:cap:" + network + ":" + date.format(DATE_FORMATTER) + ":" + clientId;
    }

    static String overUsersKey(String network, LocalDate date) {
        return "ad:cap-over:" + network + ":" + date.format(DATE_FORMATTER);
    }

    static String deniedKey(String network, LocalDate date) {
        return "ad:cap-denied:" + network + ":" + date.format(DATE_FORMATTER);
    }

    private static RedisScript<Long> scriptOf(Resource resource) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setLocation(resource);
        script.setResultType(Long.class);
        return script;
    }

    /** 오늘 상한을 넘겨 한 번이라도 거부된 사용자 수와, 거부한 횟수 */
    public record CapStat(long users, long denied) {
    }
}
