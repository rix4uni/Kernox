package com.kernox.config;

/**
 * How a terminal window is opened. Templates are tokenised like a shell command line
 * ('single' and "double" quotes group words). Placeholders:
 *   {{SHELL_CMD}}  - must be its own token; expands to the shell command that runs the script
 *   {{SHELL_LINE}} - the same command as one string (for AppleScript)
 *   {{TITLE}}      - window title
 *   {{SCRIPT}}     - native path of the run script
 *   {{RUN_DIR}}    - native path of the run directory
 */
public enum TerminalProfile {
    WINDOWS_TERMINAL("Windows Terminal (new tab)", "wt.exe -w 0 nt --title {{TITLE}} {{SHELL_CMD}}"),
    WINDOWS_TERMINAL_WINDOW("Windows Terminal (new window)", "wt.exe -w new nt --title {{TITLE}} {{SHELL_CMD}}"),
    WINDOWS_CONSOLE("Windows console (conhost)", "cmd.exe /c start {{TITLE}} {{SHELL_CMD}}"),
    GNOME_TERMINAL("GNOME Terminal", "gnome-terminal --title={{TITLE}} -- {{SHELL_CMD}}"),
    KONSOLE("Konsole", "konsole -p tabtitle={{TITLE}} -e {{SHELL_CMD}}"),
    XFCE4_TERMINAL("XFCE Terminal", "xfce4-terminal --title={{TITLE}} -x {{SHELL_CMD}}"),
    KITTY("kitty", "kitty --title {{TITLE}} {{SHELL_CMD}}"),
    ALACRITTY("Alacritty", "alacritty --title {{TITLE}} -e {{SHELL_CMD}}"),
    TERMINATOR("Terminator", "terminator -T {{TITLE}} -x {{SHELL_CMD}}"),
    XTERM("xterm", "xterm -T {{TITLE}} -e {{SHELL_CMD}}"),
    X_TERMINAL_EMULATOR("x-terminal-emulator (Debian/Kali default)", "x-terminal-emulator -e {{SHELL_CMD}}"),
    MAC_TERMINAL("macOS Terminal", "osascript -e 'tell application \"Terminal\"' -e 'activate' -e 'do script \"{{SHELL_LINE}}\"' -e 'end tell'"),
    ITERM("iTerm2", "osascript -e 'tell application \"iTerm\"' -e 'activate' -e 'create window with default profile command \"{{SHELL_LINE}}\"' -e 'end tell'"),
    BUILT_IN("Built-in (no window, output in Kernox > Runs)", ""),
    CUSTOM("Custom template", "");

    public final String label;
    public final String template;

    TerminalProfile(String label, String template) {
        this.label = label;
        this.template = template;
    }

    @Override
    public String toString() { return label; }
}
