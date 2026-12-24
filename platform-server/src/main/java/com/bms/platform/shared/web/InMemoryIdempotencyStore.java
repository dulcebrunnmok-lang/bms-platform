package com.bms.platform.shared.web;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 进程内幂等键存储，用于单实例部署与测试。
 *
 * <p>多实例部署前必须换成 Redis 实现（见 {@link IdempotencyStore} 的说明）。
 * 过期条目在访问时惰性清理，不做定时扫描。
 */
public class InMemoryIdempotencyStore implements IdempotencyStore {

    private record Entry(StoredResponse response, long expiresAtMillis) {

        boolean expired(long now) {
            return now >= expiresAtMillis;
        }

        boolean inProgress() {
            return response == null;
        }
    }

    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();

    @Override
    public Optional<StoredResponse> completed(String key) {
        Entry entry = entries.get(key);
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.expired(System.currentTimeMillis())) {
            entries.remove(key, entry);
            return Optional.empty();
        }
        return Optional.ofNullable(entry.response());
    }

    @Override
    public boolean tryStart(String key, Duration ttl) {
        long expiresAt = System.currentTimeMillis() + ttl.toMillis();
        Entry started = new Entry(null, expiresAt);
        while (true) {
            Entry existing = entries.putIfAbsent(key, started);
            if (existing == null) {
                return true;
            }
            if (existing.expired(System.currentTimeMillis())) {
                if (entries.replace(key, existing, started)) {
                    return true;
                }
                continue;
            }
            return false;
        }
    }

    @Override
    public void complete(String key, StoredResponse response, Duration ttl) {
        entries.put(key, new Entry(response, System.currentTimeMillis() + ttl.toMillis()));
    }

    @Override
    public void release(String key) {
        entries.remove(key);
    }

    /** 当前记录数（测试与指标用）。 */
    public int size() {
        return entries.size();
    }
}
