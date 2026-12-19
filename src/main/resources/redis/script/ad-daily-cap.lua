-- KEYS[1] 사용자 허용 횟수  KEYS[2] 오늘 상한 초과 사용자 집합  KEYS[3] 오늘 거부 횟수
-- ARGV[1] 상한  ARGV[2] 회원 번호  ARGV[3] 사용자 키 만료 시각(초)  ARGV[4] 집계 키 보관 초
-- 반환: 1 허용, 0 거부
local cap = tonumber(ARGV[1])
local used = tonumber(redis.call('GET', KEYS[1]) or '0')

if used < cap then
    redis.call('INCR', KEYS[1])
    redis.call('EXPIREAT', KEYS[1], ARGV[3])
    return 1
end

redis.call('SADD', KEYS[2], ARGV[2])
redis.call('EXPIRE', KEYS[2], ARGV[4])
redis.call('INCR', KEYS[3])
redis.call('EXPIRE', KEYS[3], ARGV[4])
return 0
