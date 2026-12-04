package com.example.dsfinal.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/** 同時做很多件等網路的工作：不受 CPU 核心數限制 */
class ParallelTest {

    @Test
    void keepsOrder() {
        assertEquals(List.of(2, 4, 6), Parallel.map(List.of(1, 2, 3), x -> x * 2));
    }

    @Test
    void manyWaitingTasksRunAtTheSameTime() {
        // 50 件各等 200ms：一件一件做要 10 秒；同時做應該不到 2 秒（不管電腦幾核）
        List<Integer> tasks = IntStream.range(0, 50).boxed().toList();
        long start = System.nanoTime();
        Parallel.forEach(tasks, i -> {
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        long millis = (System.nanoTime() - start) / 1_000_000;
        assertTrue(millis < 2000, "花了 " + millis + "ms");
    }

    @Test
    void exceptionIsPassedOn() {
        assertThrows(IllegalArgumentException.class, () -> Parallel.map(List.of(1, 2), x -> {
            if (x == 2) {
                throw new IllegalArgumentException("壞掉");
            }
            return x;
        }));
    }
}
