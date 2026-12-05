package de.crafterteam.gameplay.util;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** TPA-Anfragen (Ziel → Anfragender) mit Ablaufzeit. */
public final class TpaManager {

    private record Request(UUID requester, long expiresAt) {}

    private final Map<UUID, Request> pending = new ConcurrentHashMap<>();
    private final long timeoutMillis;

    public TpaManager(long timeoutSeconds) {
        this.timeoutMillis = timeoutSeconds * 1000L;
    }

    public void request(UUID requester, UUID target) {
        pending.put(target, new Request(requester, System.currentTimeMillis() + timeoutMillis));
    }

    /** Gibt den Anfragenden zurück und entfernt die Anfrage – null wenn keine/abgelaufen. */
    public UUID consume(UUID target) {
        Request request = pending.remove(target);
        if (request == null || request.expiresAt() < System.currentTimeMillis()) return null;
        return request.requester();
    }

    public boolean deny(UUID target) {
        return pending.remove(target) != null;
    }
}
