-- KEYS[1] = peakpass:inventory:{eventId}:{ticketTypeId}
-- ARGV[1] = targetAvailableQuantity
-- ARGV[2] = overwrite ('1' = force reconcile, '0' = initialize only if absent)

if ARGV[2] == '1' then
    redis.call('SET', KEYS[1], ARGV[1])
    return 'INITIALIZED'
end

local inserted = redis.call('SETNX', KEYS[1], ARGV[1])
if inserted == 1 then
    return 'INITIALIZED'
end

return 'ALREADY_EXISTS'
