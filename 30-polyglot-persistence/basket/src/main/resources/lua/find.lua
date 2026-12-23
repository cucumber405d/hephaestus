-- Reading a basket keeps it alive: the read and the new time to live belong together.
-- KEYS[1] basket; ARGV: time to live in milliseconds
redis.call('PEXPIRE', KEYS[1], ARGV[1])
return redis.call('HGETALL', KEYS[1])
