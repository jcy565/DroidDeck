package com.droiddeck.launcher.audio;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

/** Collects an owned, short-lived audio control client's output, with one deadline. */
final class BoundedProcessOutput {
    private BoundedProcessOutput() {}

    static String collect(Process process, long timeoutMillis, int maxBytes)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        FutureTask<String> drain = new FutureTask<>(() -> {
            try (InputStream in = process.getInputStream();
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    if (count > maxBytes - output.size()) {
                        // Stop collecting rather than retaining arbitrary output in memory.
                        return null;
                    }
                    output.write(buffer, 0, count);
                }
                return new String(output.toByteArray(), StandardCharsets.UTF_8);
            }
        });
        Thread reader = new Thread(drain, "pulse-control-output");
        reader.setDaemon(true);
        reader.start();
        try {
            // Wait for the stream and process using the same monotonic deadline.
            // Reading runs separately so a silent or non-closing pipe cannot
            // indefinitely block the session thread.
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) return null;
            String output = drain.get(remaining, TimeUnit.NANOSECONDS);
            if (output == null) return null;
            remaining = deadline - System.nanoTime();
            if (remaining <= 0 || !process.waitFor(remaining, TimeUnit.NANOSECONDS)) return null;
            return process.exitValue() == 0 ? output : null;
        } catch (ExecutionException | TimeoutException e) {
            return null;
        } finally {
            drain.cancel(true);
            if (process.isAlive()) process.destroyForcibly();
        }
    }
}
