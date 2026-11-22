package com.kernox.config;

/** The shell that executes the generated run script. */
public enum ShellKind {
    WSL("WSL bash (Windows)", "sh", true),
    GIT_BASH("Git Bash (Windows)", "sh", true),
    BASH("bash (Linux / macOS)", "sh", true),
    ZSH("zsh (Linux / macOS)", "sh", true),
    CMD("cmd.exe (Windows)", "bat", false),
    POWERSHELL("PowerShell (Windows)", "ps1", false);

    public final String label;
    public final String extension;
    public final boolean posix;

    ShellKind(String label, String extension, boolean posix) {
        this.label = label;
        this.extension = extension;
        this.posix = posix;
    }

    @Override
    public String toString() { return label; }
}
