/*
 * Copyright (C) 2014-2026 OpenKeeper
 *
 * OpenKeeper is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * OpenKeeper is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with OpenKeeper.  If not, see <http://www.gnu.org/licenses/>.
 */
package toniarts.openkeeper.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import toniarts.openkeeper.game.logic.GameLogicManager;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import toniarts.openkeeper.game.logic.GameLogicManager;
import toniarts.openkeeper.game.logic.IGameLogicUpdatable;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The overrun log of the game loop, and holding a game loop between frames
 */
class GameLoopTest {

    private static final long UPDATE_RATE = TimeUnit.MILLISECONDS.toNanos(10);
    private static final long SLOW_TICK_MILLIS = 80;

    @Test void stopBeforeStartReleasesConstructorOwnedSystemsAndRejectsLaterStart() {
        var starts = new AtomicInteger(); var stops = new AtomicInteger();
        var loop = new GameLoop(new IGameLogicUpdatable() {
            @Override public void start() { starts.incrementAndGet(); }
            @Override public void processTick(float tpf) { throw new AssertionError("Stopped loop ticked"); }
            @Override public void stop() { stops.incrementAndGet(); }
        }, UPDATE_RATE);
        loop.stop(); loop.stop();
        assertEquals(0, starts.get()); assertEquals(1, stops.get());
        assertThrows(IllegalThreadStateException.class, loop::start);
    }

    @Test void callbackCanRequestItsOwnStopWithoutJoiningItself() throws Exception {
        var stopped = new CountDownLatch(1); var ticks = new AtomicInteger();
        var owner = new GameLoop[1];
        owner[0] = new GameLoop(new IGameLogicUpdatable() {
            @Override public void start() { }
            @Override public void processTick(float tpf) { ticks.incrementAndGet(); owner[0].stop(); }
            @Override public void stop() { stopped.countDown(); }
        }, UPDATE_RATE);
        owner[0].start();
        try { assertTrue(stopped.await(2, TimeUnit.SECONDS)); }
        finally { owner[0].stop(); }
        assertEquals(1, ticks.get());
    }

    @Test void concurrentStopCallersWaitForTheSameCleanupAndObserveItsFailure() throws Exception {
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1); var stops = new AtomicInteger();
        var loop = new GameLoop(new IGameLogicUpdatable() {
            @Override public void start() { }
            @Override public void processTick(float tpf) { }
            @Override public void stop() {
                stops.incrementAndGet(); entered.countDown();
                try { release.await(); } catch (InterruptedException error) { throw new AssertionError(error); }
                throw new IllegalStateException("cleanup failure");
            }
        }, UPDATE_RATE);
        var first = new CompletableFuture<Throwable>(); var second = new CompletableFuture<Throwable>();
        Thread.ofVirtual().start(() -> { try { loop.stop(); first.complete(null); } catch (Throwable error) { first.complete(error); } });
        assertTrue(entered.await(2, TimeUnit.SECONDS));
        Thread.ofVirtual().start(() -> { try { loop.stop(); second.complete(null); } catch (Throwable error) { second.complete(error); } });
        try { assertFalse(first.isDone()); assertFalse(second.isDone()); }
        finally { release.countDown(); }
        assertTrue(first.get(2, TimeUnit.SECONDS) instanceof CompletionException);
        assertTrue(second.get(2, TimeUnit.SECONDS) instanceof CompletionException);
        assertEquals(1, stops.get());
    }

    @Test void startupFailureStillRetiresSystemsExactlyOnce() throws Exception {
        var stops = new AtomicInteger(); var error = new CompletableFuture<Throwable>();
        var loop = new GameLoop(new IGameLogicUpdatable() {
            @Override public void start() { throw new IllegalStateException("startup failed"); }
            @Override public void processTick(float tpf) { throw new AssertionError("Failed startup ticked"); }
            @Override public void stop() { stops.incrementAndGet(); }
        }, UPDATE_RATE);
        var field = GameLoop.class.getDeclaredField("loop"); field.setAccessible(true);
        ((Thread) field.get(loop)).setUncaughtExceptionHandler((thread, failure) -> error.complete(failure));
        loop.start();
        assertTrue(error.get(2, TimeUnit.SECONDS) instanceof IllegalStateException);
        loop.stop(); loop.stop(); assertEquals(1, stops.get());
    }

    @Test void interruptedCallerStillWaitsForActualLoopRetirement() throws Exception {
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1); var stops = new AtomicInteger();
        var loop = new GameLoop(new IGameLogicUpdatable() {
            @Override public void start() { }
            @Override public void processTick(float tpf) {
                entered.countDown();
                try { release.await(); } catch (InterruptedException error) { throw new AssertionError(error); }
            }
            @Override public void stop() { stops.incrementAndGet(); }
        }, UPDATE_RATE);
        loop.start(); assertTrue(entered.await(2, TimeUnit.SECONDS));
        var result = new CompletableFuture<Boolean>();
        Thread.ofVirtual().start(() -> {
            try { Thread.currentThread().interrupt(); loop.stop(); result.complete(Thread.currentThread().isInterrupted()); }
            catch (Throwable error) { result.completeExceptionally(error); }
        });
        try { assertFalse(result.isDone()); }
        finally { release.countDown(); }
        assertTrue(result.get(2, TimeUnit.SECONDS)); assertEquals(1, stops.get());
    }

    @Test
    void overrunLogShowsHowLongTheTickTook() throws InterruptedException {

        // Fast ticks, then one slow one. The slow one starts on time, so the time since the previous tick is short
        CountDownLatch slowTickDone = new CountDownLatch(1);
        AtomicInteger ticks = new AtomicInteger();
        IGameLogicUpdatable updatable = new IGameLogicUpdatable() {

            @Override
            public void start() {
            }

            @Override
            public void stop() {
            }

            @Override
            public void processTick(float tpf) {
                if (ticks.incrementAndGet() == 5) {
                    try {
                        Thread.sleep(SLOW_TICK_MILLIS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    slowTickDone.countDown();
                }
            }
        };

        List<LogRecord> overruns = new CopyOnWriteArrayList<>();
        Logger logger = Logger.getLogger(GameLoop.class.getName());
        Handler handler = new Handler() {

            @Override
            public void publish(LogRecord logRecord) {
                if (logRecord.getLevel().intValue() >= Level.SEVERE.intValue()) {
                    overruns.add(logRecord);
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(handler);
        GameLoop gameLoop = new GameLoop(updatable, UPDATE_RATE, "Test");
        try {
            gameLoop.start();
            assertTrue(slowTickDone.await(5, TimeUnit.SECONDS));
            Thread.sleep(50);
        } finally {
            gameLoop.stop();
            logger.removeHandler(handler);
        }

        assertFalse(overruns.isEmpty(), "The slow tick is logged");
        long loggedMillis = ((Number) overruns.get(0).getParameters()[1]).longValue();
        assertTrue(loggedMillis >= SLOW_TICK_MILLIS, "Logged " + loggedMillis + " ms");
    }

    @Test
    void timeRunsAtTheGivenSpeed() throws InterruptedException {
        CountDownLatch done = new CountDownLatch(1);
        AtomicInteger ticks = new AtomicInteger();
        double[] gameTime = {0};
        long[] startTime = {0};
        double[] realTime = {0};
        IGameLogicUpdatable updatable = new IGameLogicUpdatable() {

            @Override
            public void start() {
            }

            @Override
            public void stop() {
            }

            @Override
            public void processTick(float tpf) {
                int tick = ticks.incrementAndGet();
                if (tick == 1) {
                    startTime[0] = System.nanoTime();
                } else if (tick <= 11) {
                    gameTime[0] += tpf;
                }
                if (tick == 11) {
                    realTime[0] = (System.nanoTime() - startTime[0]) / 1_000_000_000d;
                    done.countDown();
                }
            }
        };

        // Four times as fast, with ticks a second long in game time it would take 11 seconds at normal speed
        GameLoop gameLoop = new GameLoop(updatable, TimeUnit.SECONDS.toNanos(1), "Test");
        gameLoop.setSpeed(4, TimeUnit.MILLISECONDS.toNanos(50));
        try {
            gameLoop.start();
            assertTrue(done.await(5, TimeUnit.SECONDS));
        } finally {
            gameLoop.stop();
        }

        assertEquals(4, gameTime[0] / realTime[0], 0.4);
    }

    @Test
    void testHoldWaitsForTheFrameAndHoldsTheNext() throws Exception {
        AtomicBoolean inFrame = new AtomicBoolean();
        AtomicInteger frames = new AtomicInteger();
        CountDownLatch frameStarted = new CountDownLatch(1);
        GameLoop loop = new GameLoop(new IGameLogicUpdatable() {

            @Override
            public void start() {
            }

            @Override
            public void stop() {
            }

            @Override
            public void processTick(float tpf) {
                inFrame.set(true);
                frameStarted.countDown();
                sleep(50);
                frames.incrementAndGet();
                inFrame.set(false);
            }
        }, GameLoop.INTERVAL_FPS_60, "Test");

        loop.start();
        try {
            assertTrue(frameStarted.await(5, TimeUnit.SECONDS));

            // A frame is most likely running now
            int framesWhileHeld = loop.hold(() -> {
                assertFalse(inFrame.get(), "A frame is running");
                int before = frames.get();
                sleep(200);
                return frames.get() - before;
            });

            assertEquals(0, framesWhileHeld);
            assertTrue(frames.get() > 0);
        } finally {
            loop.stop();
        }
    }

    @Test
    void testQueuedActionsWaitWhileTheLoopIsHeld() throws Exception {
        GameLogicManager logic = new GameLogicManager();
        CountDownLatch actionRun = new CountDownLatch(1);
        GameLoop loop = new GameLoop(logic, GameLoop.INTERVAL_FPS_60, "Test");

        loop.start();
        try {
            boolean runWhileHeld = loop.hold(() -> {
                logic.enqueueAction(actionRun::countDown);
                sleep(100);
                return actionRun.getCount() == 0;
            });

            assertFalse(runWhileHeld, "A player action ran while the loop was held");
            assertTrue(actionRun.await(5, TimeUnit.SECONDS));
        } finally {
            loop.stop();
        }
    }

    @Test
    void testPausedLoopCanBeHeld() throws Exception {
        GameLoop loop = new GameLoop(new GameLogicManager(), GameLoop.INTERVAL_FPS_60, "Test");

        loop.start();
        try {
            loop.pause();
            assertTrue(loop.isPaused());
            assertTrue(loop.hold(() -> true));
        } finally {
            loop.stop();
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            throw new RuntimeException(ex);
        }
    }

}
