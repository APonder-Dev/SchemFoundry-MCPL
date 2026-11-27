package dev.aponder.schemfoundry.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/** Shared Gson instance (Gson is provided by Paper). */
public final class Json {
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    /** Single-line output (append-only logs). */
    public static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();

    private Json() {
    }
}
