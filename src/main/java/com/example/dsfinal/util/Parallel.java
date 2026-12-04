package com.example.dsfinal.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 同時做很多件「大部分時間在等網路」的工作（下載網頁、呼叫搜尋 API）。
 *
 * 為什麼不用 parallelStream：parallelStream 用 Java 共用的執行緒池，執行緒數 = CPU 核心數 − 1。
 * 下載網頁時執行緒幾乎都在等網路，核心少的電腦（例如 1～2 核的免費雲端主機）就只能一個一個等，
 * 30 個網頁可能要等好幾十秒。
 *
 * 這裡改用 Java 21 的 virtual threads（虛擬執行緒）：每件工作一個很輕量的執行緒，
 * 等網路的時候不佔用 CPU 核心，所以不管電腦幾核，30 個網頁都能「同時」等。
 */
public final class Parallel {

    /** 每件工作開一個 virtual thread（不用關閉，程式結束時一起結束） */
    public static final ExecutorService EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private Parallel() {
    }

    /** 每個項目同時做 action，全部做完才回來 */
    public static <T> void forEach(Collection<T> items, Consumer<T> action) {
        map(new ArrayList<>(items), item -> {
            action.accept(item);
            return null;
        });
    }

    /** 每個項目同時算 function，結果照原本的順序回傳；任何一件丟出例外，就把那個例外丟出去 */
    public static <T, R> List<R> map(List<T> items, Function<T, R> function) {
        List<Future<R>> futures = new ArrayList<>(items.size());
        for (T item : items) {
            futures.add(EXECUTOR.submit(() -> function.apply(item)));
        }
        List<R> results = new ArrayList<>(items.size());
        for (Future<R> future : futures) {
            try {
                results.add(future.get());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("被中斷", e);
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                if (cause instanceof RuntimeException runtime) {
                    throw runtime;
                }
                if (cause instanceof Error error) {
                    throw error;
                }
                throw new IllegalStateException(cause);
            }
        }
        return results;
    }
}
