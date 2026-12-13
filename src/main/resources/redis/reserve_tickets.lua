-- KEYS[1] = peakpass:inventory:{eventId}:{ticketTypeId}
-- KEYS[2] = peakpass:reservation:{reservationId}
-- KEYS[3] = peakpass:idempotency:reserve:{userId}:{idempotencyKey}
-- ARGV[1] = quantity
-- ARGV[2] = reservationId
-- ARGV[3] = userId
-- ARGV[4] = eventId
-- ARGV[5] = ticketTypeId
-- ARGV[6] = unitPrice
-- ARGV[7] = createdAt (ISO-8601)
-- ARGV[8] = expiresAt (ISO-8601)
-- ARGV[9] = ttlSeconds
-- ARGV[10] = hasIdempotency ('1' or '0')
-- ARGV[11] = requestHash (optional)

if ARGV[10] == '1' then
    local existingVal = redis.call('GET', KEYS[3])
    if existingVal then
        local sep = string.find(existingVal, '|', 1, true)
        local existingReservationId = existingVal
        local storedHash = ''
        if sep then
            existingReservationId = string.sub(existingVal, 1, sep - 1)
            storedHash = string.sub(existingVal, sep + 1)
        end
        local reqHash = ARGV[11] or ''
        if reqHash ~= '' and storedHash ~= '' and storedHash ~= reqHash then
            return {'IDEMPOTENCY_CONFLICT', existingReservationId}
        end
        return {'DUPLICATE', existingReservationId}
    end
end

local availableStr = redis.call('GET', KEYS[1])
if not availableStr then
    return {'NOT_INITIALIZED', ''}
end

local available = tonumber(availableStr)
local qty = tonumber(ARGV[1])
if available < qty then
    return {'INSUFFICIENT', tostring(available)}
end

local remaining = redis.call('DECRBY', KEYS[1], qty)
local ttl = tonumber(ARGV[9])

redis.call('HSET', KEYS[2],
    'reservationId', ARGV[2],
    'userId', ARGV[3],
    'eventId', ARGV[4],
    'ticketTypeId', ARGV[5],
    'quantity', ARGV[1],
    'unitPrice', ARGV[6],
    'status', 'HELD',
    'released', '0',
    'createdAt', ARGV[7],
    'expiresAt', ARGV[8]
)
redis.call('EXPIRE', KEYS[2], ttl)

if ARGV[10] == '1' then
    local reqHash = ARGV[11] or ''
    local storedVal = reqHash ~= '' and (ARGV[2] .. '|' .. reqHash) or ARGV[2]
    redis.call('SET', KEYS[3], storedVal, 'EX', ttl)
end

return {'OK', tostring(remaining)}
