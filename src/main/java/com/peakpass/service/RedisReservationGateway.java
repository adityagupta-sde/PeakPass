package com.peakpass.service;

import com.peakpass.config.RedisReservationProperties;
import com.peakpass.enums.ReservationStatus;
import com.peakpass.exception.RedisUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class RedisReservationGateway {

    private final StringRedisTemplate stringRedisTemplate;
    @SuppressWarnings("rawtypes")
    private final DefaultRedisScript<List> reserveTicketsScript;
    private final DefaultRedisScript<String> releaseTicketsScript;
    private final DefaultRedisScript<String> confirmReservationScript;
    private final DefaultRedisScript<String> initInventoryScript;
    private final RedisReservationProperties properties;

    public enum ReserveOutcome {
        OK,
        INSUFFICIENT,
        NOT_INITIALIZED,
        DUPLICATE,
        IDEMPOTENCY_CONFLICT
    }

    public record ReserveScriptResult(ReserveOutcome outcome, String detail) {
    }

    public ReserveScriptResult reserveTickets(
            String reservationId,
            Long userId,
            Long eventId,
            Long ticketTypeId,
            int quantity,
            BigDecimal unitPrice,
            Instant createdAt,
            Instant expiresAt,
            String idempotencyKey
    ) {
        boolean hasIdempotency = idempotencyKey != null && !idempotencyKey.isBlank();
        String idemKey = hasIdempotency
                ? idempotencyKey(userId, idempotencyKey.trim())
                : "peakpass:idempotency:none";

        List<String> keys = List.of(
                inventoryKey(eventId, ticketTypeId),
                reservationKey(reservationId),
                idemKey
        );

        String requestHash = hasIdempotency
                ? eventId + ":" + ticketTypeId + ":" + quantity
                : "";

        try {
            @SuppressWarnings("unchecked")
            List<Object> rawResult = stringRedisTemplate.execute(
                    reserveTicketsScript,
                    keys,
                    String.valueOf(quantity),
                    reservationId,
                    String.valueOf(userId),
                    String.valueOf(eventId),
                    String.valueOf(ticketTypeId),
                    unitPrice.toPlainString(),
                    createdAt.toString(),
                    expiresAt.toString(),
                    String.valueOf(Math.max(1L, properties.getReservationTtlSeconds())),
                    hasIdempotency ? "1" : "0",
                    requestHash
            );

            if (rawResult == null || rawResult.isEmpty()) {
                throw new RedisUnavailableException("Empty response from Redis reserve Lua script");
            }

            String statusCode = String.valueOf(rawResult.get(0));
            String detail = rawResult.size() > 1 && rawResult.get(1) != null ? String.valueOf(rawResult.get(1)) : "";

            return switch (statusCode) {
                case "OK" -> new ReserveScriptResult(ReserveOutcome.OK, detail);
                case "INSUFFICIENT" -> new ReserveScriptResult(ReserveOutcome.INSUFFICIENT, detail);
                case "NOT_INITIALIZED" -> new ReserveScriptResult(ReserveOutcome.NOT_INITIALIZED, detail);
                case "DUPLICATE" -> new ReserveScriptResult(ReserveOutcome.DUPLICATE, detail);
                case "IDEMPOTENCY_CONFLICT" -> new ReserveScriptResult(ReserveOutcome.IDEMPOTENCY_CONFLICT, detail);
                default -> throw new IllegalStateException("Unexpected reserve Lua result: " + statusCode);
            };
        } catch (DataAccessException ex) {
            throw new RedisUnavailableException("Redis is unavailable during ticket reservation", ex);
        }
    }

    public String releaseTickets(
            String reservationId,
            Long eventId,
            Long ticketTypeId,
            int quantity,
            ReservationStatus targetStatus
    ) {
        return releaseTickets(reservationId, eventId, ticketTypeId, quantity, targetStatus, null);
    }

    public String releaseTickets(
            String reservationId,
            Long eventId,
            Long ticketTypeId,
            int quantity,
            ReservationStatus targetStatus,
            Long maxAvailableCeiling
    ) {
        List<String> keys = List.of(
                inventoryKey(eventId, ticketTypeId),
                reservationKey(reservationId),
                releasedGuardKey(reservationId)
        );

        String ceilingArg = maxAvailableCeiling != null ? String.valueOf(Math.max(0L, maxAvailableCeiling)) : "";

        try {
            String result = stringRedisTemplate.execute(
                    releaseTicketsScript,
                    keys,
                    String.valueOf(quantity),
                    targetStatus.name(),
                    String.valueOf(Math.max(60L, properties.getReleaseGuardTtlSeconds())),
                    ceilingArg
            );
            log.debug("[V3] Redis release script for reservationId={}, targetStatus={} returned {}",
                    reservationId, targetStatus, result);
            return result != null ? result : "UNKNOWN";
        } catch (DataAccessException ex) {
            throw new RedisUnavailableException("Redis is unavailable while releasing reservation " + reservationId, ex);
        }
    }

    public String confirmReservation(String reservationId, String bookingReference) {
        try {
            String result = stringRedisTemplate.execute(
                    confirmReservationScript,
                    List.of(reservationKey(reservationId)),
                    bookingReference
            );
            log.debug("[V3] Redis confirm script for reservationId={} returned {}", reservationId, result);
            return result != null ? result : "UNKNOWN";
        } catch (DataAccessException ex) {
            throw new RedisUnavailableException("Redis is unavailable while confirming reservation " + reservationId, ex);
        }
    }

    public String initializeInventory(Long eventId, Long ticketTypeId, long availableQuantity, boolean overwrite) {
        try {
            return stringRedisTemplate.execute(
                    initInventoryScript,
                    List.of(inventoryKey(eventId, ticketTypeId)),
                    String.valueOf(availableQuantity),
                    overwrite ? "1" : "0"
            );
        } catch (DataAccessException ex) {
            throw new RedisUnavailableException("Redis is unavailable while initializing inventory", ex);
        }
    }

    public Optional<Long> getAvailableQuantity(Long eventId, Long ticketTypeId) {
        try {
            String value = stringRedisTemplate.opsForValue().get(inventoryKey(eventId, ticketTypeId));
            if (value == null) {
                return Optional.empty();
            }
            return Optional.of(Long.parseLong(value));
        } catch (DataAccessException ex) {
            throw new RedisUnavailableException("Redis is unavailable while reading inventory availability", ex);
        }
    }

    public void clearIdempotencyKeyIfMatches(Long userId, String idempotencyKey, String reservationId) {
        if (userId == null || idempotencyKey == null || idempotencyKey.isBlank()
                || reservationId == null || reservationId.isBlank()) {
            return;
        }
        String key = idempotencyKey(userId, idempotencyKey.trim());
        DefaultRedisScript<Long> clearScript = new DefaultRedisScript<>(
                "local v = redis.call('GET', KEYS[1]); " +
                "if v and (v == ARGV[1] or string.sub(v, 1, #ARGV[2]) == ARGV[2]) then " +
                "return redis.call('DEL', KEYS[1]); end; return 0",
                Long.class
        );
        stringRedisTemplate.execute(clearScript, List.of(key), reservationId, reservationId + "|");
    }

    public static String inventoryKey(Long eventId, Long ticketTypeId) {
        return "peakpass:inventory:" + eventId + ":" + ticketTypeId;
    }

    public static String reservationKey(String reservationId) {
        return "peakpass:reservation:" + reservationId;
    }

    public static String releasedGuardKey(String reservationId) {
        return "peakpass:released:" + reservationId;
    }

    public static String idempotencyKey(Long userId, String idempotencyKey) {
        return "peakpass:idempotency:reserve:" + userId + ":" + idempotencyKey;
    }
}
