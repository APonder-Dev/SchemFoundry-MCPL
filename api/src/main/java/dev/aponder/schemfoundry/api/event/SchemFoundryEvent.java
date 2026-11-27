package dev.aponder.schemfoundry.api.event;

import org.bukkit.event.Event;

/** Base class. Every SchemFoundry event is fired synchronously on the server main thread. */
public abstract class SchemFoundryEvent extends Event {
    protected SchemFoundryEvent() {
        super(false);
    }
}
