package com.droiddeck.launcher.audio;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

public class BoundedProcessOutputTest {
    private static class Client extends Process {
        final InputStream output;
        final int status;
        volatile boolean alive = true;
        volatile boolean destroyed;
        boolean exits = true;

        Client(InputStream output, int status) {
            this.output = output;
            this.status = status;
        }
        @Override public InputStream getInputStream() { return output; }
        @Override public InputStream getErrorStream() { return new ByteArrayInputStream(new byte[0]); }
        @Override public OutputStream getOutputStream() { return new ByteArrayOutputStream(); }
        @Override public int waitFor() { alive = false; return status; }
        @Override public boolean waitFor(long timeout, TimeUnit unit) throws InterruptedException {
            if (!exits) {
                unit.sleep(timeout);
                return false;
            }
            alive = false;
            return true;
        }
        @Override public int exitValue() {
            if (alive) throw new IllegalThreadStateException();
            return status;
        }
        @Override public boolean isAlive() { return alive; }
        @Override public void destroy() { destroyed = true; alive = false; }
        @Override public Process destroyForcibly() { destroy(); return this; }
    }
    private static Client client(String output, int status) {
        return new Client(new ByteArrayInputStream(output.getBytes(StandardCharsets.UTF_8)), status);
    }

    @Test public void successAndEmptyOutputAreDistinctFromFailure() throws Exception {
        assertEquals("sink", BoundedProcessOutput.collect(client("sink", 0), 2000, 4));
        assertEquals("", BoundedProcessOutput.collect(client("", 0), 2000, 4));
        assertNull(BoundedProcessOutput.collect(client("sink", 1), 2000, 4));
    }

    @Test public void excessiveOutputIsRejectedAndClientStopped() throws Exception {
        Client c = client("12345", 0);
        assertNull(BoundedProcessOutput.collect(c, 2000, 4));
        assertTrue(c.destroyed);
    }

    @Test(timeout = 3000) public void silentPipeCannotHoldCallerIndefinitely() throws Exception {
        CountDownLatch blocked = new CountDownLatch(1);
        Client c = new Client(new InputStream() {
            @Override public int read() throws IOException {
                try { blocked.await(); return -1; }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException(e); }
            }
        }, 0);
        try {
            assertNull(BoundedProcessOutput.collect(c, 100, 16));
            assertTrue(c.destroyed);
        } finally { blocked.countDown(); }
    }

    @Test(timeout = 3000) public void eofDoesNotRemoveProcessDeadline() throws Exception {
        Client c = client("ok", 0);
        c.exits = false;
        assertNull(BoundedProcessOutput.collect(c, 100, 16));
        assertTrue(c.destroyed);
    }

    @Test(timeout = 3000) public void interruptionCancelsOwnedClient() throws Exception {
        CountDownLatch reading = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Client c = new Client(new InputStream() {
            @Override public int read() throws IOException {
                reading.countDown();
                try { release.await(); return -1; }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException(e); }
            }
        }, 0);
        java.util.concurrent.atomic.AtomicBoolean interrupted = new java.util.concurrent.atomic.AtomicBoolean();
        Thread caller = new Thread(() -> {
            try { BoundedProcessOutput.collect(c, 5000, 16); }
            catch (InterruptedException e) { interrupted.set(true); }
        });
        caller.setDaemon(true);
        caller.start();
        try {
            assertTrue(reading.await(1, TimeUnit.SECONDS));
            caller.interrupt();
            caller.join(1000);
            assertFalse(caller.isAlive());
            assertTrue(interrupted.get());
            assertTrue(c.destroyed);
        } finally {
            release.countDown();
            caller.interrupt();
        }
    }
}
