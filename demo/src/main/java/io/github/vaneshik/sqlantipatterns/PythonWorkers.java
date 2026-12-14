package io.github.vaneshik.sqlantipatterns;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Bounded, exclusive conversations. Only the interpreter and imported modules are reused. */
final class PythonWorkers {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Semaphore permits = new Semaphore(2, true);
    private final ConcurrentLinkedQueue<Idle> idle = new ConcurrentLinkedQueue<>();
    private final Path directory;

    PythonWorkers(Path directory) {
        this.directory = directory;
    }

    // Each return creates a new lease. An old timer cannot retire a reused worker.
    private final class Idle implements Runnable {
        final Process process;

        Idle(Process process) {
            this.process = process;
        }

        @Override
        public void run() {
            if (idle.remove(this)) {
                process.destroyForcibly();
            }
        }
    }

    private Process acquire() throws IOException {
        for (Idle lease; (lease = idle.poll()) != null;) {
            if (lease.process.isAlive()) {
                return lease.process;
            }
        }
        return new ProcessBuilder("python3", "-I", "-B", "-u", "-c",
                "import runpy,sys; sys.path.insert(0,sys.argv[1]); "
                        + "runpy.run_path(sys.argv[1]+'/worker.py',run_name='__main__')",
                directory.toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
    }

    private static String exchange(Process process, byte[] input) throws IOException {
        var stdin = process.getOutputStream();
        stdin.write(input);
        stdin.write('\n');
        stdin.flush();
        String line = process.inputReader(StandardCharsets.UTF_8).readLine();
        if (line == null) {
            throw new IOException("Python stopped before returning a result. Check demo/requirements.txt.");
        }
        return line;
    }

    <T> T call(Map<String, Object> request, TypeReference<T> type) {
        try {
            if (!permits.tryAcquire(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Python analysis queue exceeded 10 seconds");
            }
            Process process = null;
            try {
                byte[] input = JSON.writeValueAsBytes(request);
                var worker = process = acquire();
                var task = new FutureTask<>(() -> exchange(worker, input));
                // Bound both pipe writes and reads. Interrupting a caller must discard its reply.
                Thread.ofPlatform().daemon().name("sql-analysis-io").inheritInheritableThreadLocals(false).start(task);
                String line = task.get(10, TimeUnit.SECONDS);
                T result = JSON.readValue(line, type);
                var lease = new Idle(process);
                idle.add(lease);
                process = null;
                CompletableFuture.delayedExecutor(60, TimeUnit.SECONDS).execute(lease);
                return result;
            } finally {
                if (process != null) {
                    process.destroyForcibly();
                }
                permits.release();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Property analysis interrupted", e);
        } catch (TimeoutException e) {
            throw new IllegalStateException("Property analysis process exceeded 10 seconds", e);
        } catch (IOException | ExecutionException e) {
            throw new IllegalStateException("Cannot run property analysis with python3", e);
        }
    }
}
