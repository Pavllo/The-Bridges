package com.mineplexbridges.admin;

import com.mineplexbridges.platform.SchedulerAdapter;
import org.bukkit.command.CommandSender;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.logging.Logger;

/** Who changed what. Written to audit.log and the console. */
public final class AuditLog {

    private final Path file;
    private final SchedulerAdapter scheduler;
    private final Logger logger;

    public AuditLog(Path folder, SchedulerAdapter scheduler, Logger logger) {
        this.file = folder.resolve("audit.log");
        this.scheduler = scheduler;
        this.logger = logger;
    }

    public void write(CommandSender actor, String action) {
        String clean = action.replaceAll("[\\r\\n\\p{Cntrl}]", " ");
        String line = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS) + " " + actor.getName() + ": " + clean;
        logger.info("[audit] " + actor.getName() + ": " + clean);
        scheduler.async(() -> {
            synchronized (this) {
                try {
                    Files.writeString(file, line + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                } catch (IOException e) {
                    logger.warning("Could not write audit.log: " + e.getMessage());
                }
                return null;
            }
        });
    }
}
