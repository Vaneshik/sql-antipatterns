package io.github.vaneshik.sqlantipatterns;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.core.type.TypeReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PythonWorkersTest {
    @Test
    void concurrentRequestsKeepTheirOwnTextAndTableFacts() throws Exception {
        try (var group = Executors.newFixedThreadPool(6)) {
            var start = new CountDownLatch(1);
            var results = new ArrayList<Future<?>>();
            for (int i = 0; i < 32; i++) {
                int n = i;
                results.add(group.submit(() -> {
                    start.await();
                    String column = n % 2 == 0 ? "id" : "name";
                    String sql = "SELECT DISTINCT " + column + " AS \"номер 🐘 " + n + "\"\nFROM customer";
                    var answer = new Analyzer().analyze(sql);
                    assertEquals(n % 2 == 0, answer.optimized().changed());
                    assertEquals(n % 2 == 0 ? sql.replace("DISTINCT ", "") + ";" : sql, answer.optimized().sql());
                    return null;
                }));
            }
            start.countDown();
            for (var result : results) {
                result.get(20, TimeUnit.SECONDS);
            }
        }
    }

    @Test
    void failedOrInterruptedExchangeCannotPolluteTheNextOne(@TempDir Path dir) throws Exception {
        // This subprocess is deliberately minimal: force EOF and a blocked read at the I/O boundary.
        Files.writeString(dir.resolve("worker.py"), """
                import sys, json, pathlib
                for line in sys.stdin.buffer:
                    command = json.loads(line)["command"]
                    if command == "exit":
                        sys.exit(1)
                    if command == "block":
                        pathlib.Path(sys.argv[1], "started").touch()
                        sys.stdin.buffer.readline()
                    print(json.dumps(command), flush=True)
                """);
        var workers = new PythonWorkers(dir);
        var type = new TypeReference<String>() {};
        assertThrows(IllegalStateException.class, () -> workers.call(Map.of("command", "exit"), type));
        try (var watcher = dir.getFileSystem().newWatchService()) {
            dir.register(watcher, java.nio.file.StandardWatchEventKinds.ENTRY_CREATE);
            var interrupted = new java.util.concurrent.FutureTask<>(() -> {
                assertThrows(IllegalStateException.class, () -> workers.call(Map.of("command", "block"), type));
                return Thread.currentThread().isInterrupted();
            });
            var thread = Thread.ofPlatform().start(interrupted);
            try {
                assertNotNull(watcher.poll(5, TimeUnit.SECONDS));
                assertTrue(Files.exists(dir.resolve("started")));
            } finally {
                thread.interrupt();
            }
            assertTrue(interrupted.get(5, TimeUnit.SECONDS));
        }
        // Larger than a typical pipe, with JSON framing characters inside the string.
        String text = "привет\n🐘\r\"".repeat(16000);
        assertEquals(text, workers.call(Map.of("command", text), type));
    }
}
