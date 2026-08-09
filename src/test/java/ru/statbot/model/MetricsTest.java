package ru.statbot.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MetricsTest {
    @Test
    void addsEveryMetric() {
        Metrics result = new Metrics(1, 10, 4, 2, 1, 0)
                .add(new Metrics(1, 20, 5, 3, 2, 1));
        assertEquals(new Metrics(2, 30, 9, 5, 3, 1), result);
    }
}
