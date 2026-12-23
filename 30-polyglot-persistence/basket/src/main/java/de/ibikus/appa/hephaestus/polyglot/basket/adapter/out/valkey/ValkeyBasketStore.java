package de.ibikus.appa.hephaestus.polyglot.basket.adapter.out.valkey;

import de.ibikus.appa.hephaestus.polyglot.basket.application.port.out.BasketStore;
import de.ibikus.appa.hephaestus.polyglot.basket.domain.BasketId;
import de.ibikus.appa.hephaestus.polyglot.basket.domain.InvalidQuantityException;
import de.ibikus.appa.hephaestus.polyglot.basket.domain.QuantityChange;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

/**
 * A basket is one hash: field = item id, value = quantity. Both operations are Lua scripts, which Valkey runs one at a
 * time, so a change and its new time to live are one step for everybody else.
 */
@Repository
class ValkeyBasketStore implements BasketStore {

    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> CHANGE =
            RedisScript.of(new ClassPathResource("lua/change-quantity.lua"), List.class);

    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> FIND = RedisScript.of(new ClassPathResource("lua/find.lua"), List.class);

    private static final List<String> TOO_MANY = List.of("TOO_MANY");

    private final StringRedisTemplate valkey;
    private final String ttlMillis;

    ValkeyBasketStore(StringRedisTemplate valkey, BasketProperties properties) {
        this.valkey = valkey;
        this.ttlMillis = Long.toString(properties.ttl().toMillis());
    }

    @Override
    public Map<UUID, Integer> change(BasketId id, QuantityChange change) {
        var answer = valkey.execute(
                CHANGE,
                List.of(key(id)),
                change.itemId().toString(),
                Integer.toString(change.delta()),
                Integer.toString(QuantityChange.MAX_QUANTITY),
                ttlMillis);
        if (TOO_MANY.equals(answer)) {
            throw new InvalidQuantityException(
                    "A basket holds at most " + QuantityChange.MAX_QUANTITY + " pieces of one item");
        }
        return quantities(answer);
    }

    @Override
    public Map<UUID, Integer> find(BasketId id) {
        return quantities(valkey.execute(FIND, List.of(key(id)), ttlMillis));
    }

    @Override
    public void delete(BasketId id) {
        valkey.delete(key(id));
    }

    private static String key(BasketId id) {
        return "basket:" + id.value();
    }

    /** HGETALL in a script answers field, value, field, value, ... */
    private static Map<UUID, Integer> quantities(List<?> answer) {
        var quantities = new TreeMap<UUID, Integer>();
        for (int i = 0; i < answer.size(); i += 2) {
            quantities.put(UUID.fromString((String) answer.get(i)), Integer.valueOf((String) answer.get(i + 1)));
        }
        return quantities;
    }
}
