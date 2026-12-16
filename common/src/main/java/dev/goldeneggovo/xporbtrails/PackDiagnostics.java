package dev.goldeneggovo.xporbtrails;

import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

final class PackDiagnostics {
    private static final List<String> messages = new ArrayList<>();
    private static final int MAX_MESSAGES = 256;

    static void clear() {
        messages.clear();
    }

    static void warn(String message) {
        LoggerFactory.getLogger("XP Orb Trails").warn("{}", message);
        if (messages.size() < MAX_MESSAGES) messages.add(message);
        else if (messages.size() == MAX_MESSAGES) messages.add("Further diagnostics are in the log.");
    }

    static List<String> messages() {
        return List.copyOf(messages);
    }

    private PackDiagnostics() {}
}
