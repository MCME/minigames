package com.mcmiddleearth.minigames.testutil;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * Takes what the given loggers write while it is open, keeps it out of the test output, and hands it to the test.
 * Closing puts the loggers back as they were. The plugin's logger is shared by name across the test classes of a run,
 * so a capture that isn't closed would silence every later test: use it in a try-with-resources block.
 */
public final class LogCapture implements AutoCloseable {

    private final List<LogRecord> records = new ArrayList<>();
    private final List<Logger> loggers;
    private final List<Boolean> parentHandlers = new ArrayList<>();
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            synchronized (records) {
                records.add(record);
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    private LogCapture(List<Logger> loggers) {
        this.loggers = loggers;
        for (Logger logger : loggers) {
            parentHandlers.add(logger.getUseParentHandlers());
            logger.setUseParentHandlers(false);
            logger.addHandler(handler);
        }
    }

    /** Starts taking what the loggers write. */
    public static LogCapture of(Logger... loggers) {
        return new LogCapture(List.of(loggers));
    }

    /** Everything written so far, in order. */
    public List<LogRecord> records() {
        synchronized (records) {
            return List.copyOf(records);
        }
    }

    /** The messages written at the level or above, in order. */
    public List<String> messagesAtLeast(Level level) {
        return records().stream().filter(r -> r.getLevel().intValue() >= level.intValue())
                .map(LogRecord::getMessage).toList();
    }

    /** The records written at exactly the level, in order. */
    public List<LogRecord> at(Level level) {
        return records().stream().filter(r -> r.getLevel().equals(level)).toList();
    }

    @Override
    public void close() {
        for (int i = 0; i < loggers.size(); i++) {
            loggers.get(i).removeHandler(handler);
            loggers.get(i).setUseParentHandlers(parentHandlers.get(i));
        }
    }
}
