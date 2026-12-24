package com.muro_akhaladze.gym_task.logging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Audit trail for security events, written by the "SECURITY_AUDIT" logger to its own file
 * (gym-management-security.log, see logback-spring.xml) as well as the main log.
 * Lines look like {@code event=LOGIN_FAILURE user=Liam.Anderson ip=127.0.0.1 method=JWT}.
 * Only usernames, IPs, paths and outcomes are logged: never passwords, hashes, tokens or headers.
 */
public final class SecurityAudit {

    private static final Logger AUDIT = LoggerFactory.getLogger("SECURITY_AUDIT");

    private SecurityAudit() {
    }

    /** A normal security event (successful login, logout, password change...). */
    public static void info(String event, String details, Object... args) {
        if (AUDIT.isInfoEnabled()) {
            AUDIT.info("event=" + event + " " + details, sanitize(args));
        }
    }

    /** A suspicious or rejected event (wrong password, lockout, access denied...). */
    public static void warn(String event, String details, Object... args) {
        if (AUDIT.isWarnEnabled()) {
            AUDIT.warn("event=" + event + " " + details, sanitize(args));
        }
    }

    /** Strips line breaks from client-supplied values so nobody can forge extra log lines. */
    public static String safe(Object value) {
        if (value == null) {
            return "-";
        }
        String text = value.toString().replaceAll("[\\r\\n\\t]", "_");
        return text.length() > 100 ? text.substring(0, 100) + "..." : text;
    }

    private static Object[] sanitize(Object[] args) {
        Object[] out = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            out[i] = args[i] instanceof Number ? args[i] : safe(args[i]);
        }
        return out;
    }
}
