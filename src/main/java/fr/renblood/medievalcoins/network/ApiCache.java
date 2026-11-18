package fr.renblood.medievalcoins.network;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;

public final class ApiCache {
    private static final ConcurrentHashMap<String, Entry> ENTRIES = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Flight> IN_FLIGHT = new ConcurrentHashMap<>();
    private static final Object LIFECYCLE = new Object();

    private ApiCache() {}

    @SuppressWarnings("unchecked")
    public static <T> T get(String key) {
        Entry entry = ENTRIES.get(key);
        if (entry == null) return null;
        if (entry.expiresAtNanos < System.nanoTime()) {
            ENTRIES.remove(key, entry);
            return null;
        }
        return (T) entry.value;
    }

    public static void put(String key, Object value, Duration ttl) {
        if (value == null || ttl.isZero() || ttl.isNegative()) return;
        ENTRIES.put(key, new Entry(value, System.nanoTime() + ttl.toNanos()));
    }

    /** Synchronous read API for existing worker callers; only its owner performs HTTP.
     * Invalidations detach old reads without cancelling a request another caller needs.
     * An obsolete result can finish for its original callers but cannot refill the cache.
     */
    @SuppressWarnings("unchecked")
    public static <T> T load(String key, Duration ttl, Loader<T> loader) throws Exception {
        Flight flight;
        boolean owner;
        synchronized (LIFECYCLE) {
            T cached = get(key);
            if (cached != null) return cached;
            flight = IN_FLIGHT.get(key);
            owner = flight == null;
            if (owner) {
                flight = new Flight(new CompletableFuture<>());
                IN_FLIGHT.put(key, flight);
            }
        }
        if (!owner) {
            try {
                return (T) flight.result.get();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw interrupted;
            } catch (ExecutionException failed) {
                if (failed.getCause() instanceof Exception exception) throw exception;
                if (failed.getCause() instanceof Error error) throw error;
                throw new IllegalStateException(failed.getCause());
            }
        }
        try {
            T value = loader.load();
            synchronized (LIFECYCLE) {
                if (IN_FLIGHT.get(key) == flight) put(key, value, ttl);
            }
            flight.result.complete(value);
            return value;
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            flight.result.completeExceptionally(failure);
            throw failure;
        } catch (Error failure) {
            flight.result.completeExceptionally(failure);
            throw failure;
        } finally {
            IN_FLIGHT.remove(key, flight);
        }
    }

    public static void invalidatePrefix(String prefix) {
        synchronized (LIFECYCLE) {
            ENTRIES.keySet().removeIf(key -> key.startsWith(prefix));
            IN_FLIGHT.keySet().removeIf(key -> key.startsWith(prefix));
        }
    }

    public static void clear() {
        synchronized (LIFECYCLE) {
            ENTRIES.clear();
            IN_FLIGHT.clear();
        }
    }

    @FunctionalInterface public interface Loader<T> { T load() throws Exception; }
    private record Entry(Object value, long expiresAtNanos) {}
    private record Flight(CompletableFuture<Object> result) {}
}
