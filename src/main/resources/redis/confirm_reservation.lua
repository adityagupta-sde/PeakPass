-- KEYS[1] = peakpass:reservation:{reservationId}
-- ARGV[1] = bookingReference

if redis.call('EXISTS', KEYS[1]) == 0 then
    return 'NOT_FOUND'
end

local status = redis.call('HGET', KEYS[1], 'status')
if status == 'CONFIRMED' then
    return 'ALREADY_CONFIRMED'
end
if status ~= 'HELD' then
    return 'INVALID_STATE:' .. tostring(status)
end

redis.call('HSET', KEYS[1], 'status', 'CONFIRMED', 'bookingReference', ARGV[1])
return 'CONFIRMED'
