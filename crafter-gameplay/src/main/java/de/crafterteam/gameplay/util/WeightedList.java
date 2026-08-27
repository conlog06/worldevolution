package de.crafterteam.gameplay.util;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Gewichtete Zufallsauswahl (Material-Pools, LuckyBlock-Events, Loot). */
public final class WeightedList<T> {

    private record Entry<T>(T value, int weight) {}

    private final List<Entry<T>> entries = new ArrayList<>();
    private int totalWeight = 0;

    public WeightedList<T> add(T value, int weight) {
        if (weight > 0) {
            entries.add(new Entry<>(value, weight));
            totalWeight += weight;
        }
        return this;
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public T pick() {
        int roll = ThreadLocalRandom.current().nextInt(totalWeight);
        for (Entry<T> entry : entries) {
            roll -= entry.weight();
            if (roll < 0) return entry.value();
        }
        return entries.getLast().value();
    }
}
