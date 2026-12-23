-- One change of a basket as one atomic operation: nobody gets in between the read and the write.
-- KEYS[1] basket; ARGV: item id, change (+/-), highest quantity of one item, time to live in milliseconds
-- Returns item id, quantity, item id, quantity, ... or one TOO_MANY (then nothing has changed)
local quantity = tonumber(redis.call('HGET', KEYS[1], ARGV[1]) or '0') + tonumber(ARGV[2])
if quantity > tonumber(ARGV[3]) then
    return { 'TOO_MANY' }
end
if quantity > 0 then
    redis.call('HSET', KEYS[1], ARGV[1], quantity)
else
    redis.call('HDEL', KEYS[1], ARGV[1])
end
redis.call('PEXPIRE', KEYS[1], ARGV[4])
return redis.call('HGETALL', KEYS[1])
