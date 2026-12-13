-- KEYS[1] = peakpass:inventory:{eventId}:{ticketTypeId}
-- KEYS[2] = peakpass:reservation:{reservationId}
-- KEYS[3] = peakpass:released:{reservationId}
-- ARGV[1] = quantity
-- ARGV[2] = targetStatus ('CANCELLED' | 'EXPIRED' | 'FAILED')
-- ARGV[3] = guardTtlSeconds
-- ARGV[4] = optional maxAvailableCeiling (empty string = uncapped)

if redis.call('GET', KEYS[3]) then
    return 'ALREADY_RELEASED'
end

if redis.call('EXISTS', KEYS[2]) == 1 then
    local status = redis.call('HGET', KEYS[2], 'status')
    local released = redis.call('HGET', KEYS[2], 'released')
    if released == '1' then
        redis.call('SET', KEYS[3], '1', 'EX', tonumber(ARGV[3]))
        return 'ALREADY_RELEASED'
    end
    if status and status ~= 'HELD' then
        return 'INVALID_STATE:' .. status
    end
    redis.call('HSET', KEYS[2], 'status', ARGV[2], 'released', '1')
end

if redis.call('EXISTS', KEYS[1]) == 1 then
    local currentStr = redis.call('GET', KEYS[1])
    local current = tonumber(currentStr) or 0
    local nextVal = current + tonumber(ARGV[1])
    if ARGV[4] and ARGV[4] ~= '' then
        local ceiling = tonumber(ARGV[4])
        if ceiling ~= nil and nextVal > ceiling then
            nextVal = ceiling
        end
    end
    redis.call('SET', KEYS[1], tostring(nextVal))
end

redis.call('SET', KEYS[3], '1', 'EX', tonumber(ARGV[3]))
return 'RELEASED'
