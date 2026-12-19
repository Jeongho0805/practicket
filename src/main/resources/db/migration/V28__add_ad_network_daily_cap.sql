-- 사용자(client) 한 명이 하루에 이 네트워크를 부를 수 있는 횟수. NULL 이면 제한 없음.
-- 값은 운영자가 관리자 광고 설정에서 넣는다.
ALTER TABLE `ad_network_exposure`
  ADD COLUMN `daily_cap` int DEFAULT NULL;
