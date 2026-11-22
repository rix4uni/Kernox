package com.kernox.core;

import com.kernox.config.Tool;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

/** One launched tool execution. */
public final class Run {
    public enum Status { STARTING, RUNNING, DONE, FAILED, STOPPED, LAUNCH_ERROR }

    public int id;   // reassigned chronologically when runs are restored on startup
    public final Tool tool;
    public final String target;
    public final int inputCount;
    public final LocalDateTime started;
    public final Path runDir;
    public final Path outputFile;
    public final Path scriptFile;
    public final Path exitFile;
    public final Path consoleFile;
    public final Path launcherLog;
    public final List<String> launchCommand;
    public final boolean builtIn;
    public final String command;

    public volatile Process process;
    public volatile Status status = Status.STARTING;
    public volatile Integer exitCode;
    public volatile String note = "";
    public volatile long outputSize;
    public volatile int lines;
    /** Set when the run finishes; cleared when the user opens it in the Runs tab (the unread badge). */
    public volatile boolean unread;
    volatile long countedSize = -1;
    volatile boolean imported;

    public Run(int id, Tool tool, String target, int inputCount, Path runDir, Path outputFile, Path scriptFile,
               List<String> launchCommand, boolean builtIn, String command) {
        this(id, tool, target, inputCount, runDir, outputFile, scriptFile, launchCommand, builtIn, command, LocalDateTime.now());
    }

    public Run(int id, Tool tool, String target, int inputCount, Path runDir, Path outputFile, Path scriptFile,
               List<String> launchCommand, boolean builtIn, String command, LocalDateTime started) {
        this.id = id;
        this.tool = tool;
        this.target = target;
        this.inputCount = inputCount;
        this.started = started;
        this.runDir = runDir;
        this.outputFile = outputFile;
        this.scriptFile = scriptFile;
        this.exitFile = runDir.resolve(".exitcode");
        this.consoleFile = runDir.resolve("console.log");
        this.launcherLog = runDir.resolve("launcher.log");
        this.launchCommand = launchCommand;
        this.builtIn = builtIn;
        this.command = command;
    }

    public boolean isActive() {
        return status == Status.STARTING || status == Status.RUNNING;
    }

    /** File shown in the viewer: the tool output, or the console log for built-in runs. */
    public Path viewFile() {
        try {
            if (builtIn && Files.exists(consoleFile)) return consoleFile;
            if (Files.exists(outputFile)) return outputFile;
        } catch (Exception ignored) { }
        return builtIn ? consoleFile : outputFile;
    }
}
