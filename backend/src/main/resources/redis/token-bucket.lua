-- KEYS[1] bucket, ARGV[1] tokens added per minute, ARGV[2] most tokens it holds, ARGV[3] tokens wanted.
-- Takes them and returns 0, or takes nothing and returns the milliseconds until they are there.
local rate = tonumber(ARGV[1]) / 60000  -- tokens per millisecond
local burst = tonumber(ARGV[2])
local wanted = math.min(tonumber(ARGV[3]), burst)  -- more than it can hold would wait forever
local time = redis.call('TIME')         -- Redis's clock, so all app copies agree
local now = time[1] * 1000 + math.floor(time[2] / 1000)

local saved = redis.call('HMGET', KEYS[1], 'tokens', 'at')
local tokens = burst                    -- a new bucket starts full
if saved[1] then
    tokens = math.min(burst, tonumber(saved[1]) + math.max(0, now - tonumber(saved[2])) * rate)
end

local wait = 0
if tokens >= wanted then
    tokens = tokens - wanted
else
    wait = math.ceil((wanted - tokens) / rate)
end
redis.call('HSET', KEYS[1], 'tokens', tostring(tokens), 'at', now)
redis.call('PEXPIRE', KEYS[1], math.ceil(burst / rate))  -- full again by then: same as no key
return wait
