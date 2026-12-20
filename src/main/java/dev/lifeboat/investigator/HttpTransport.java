package dev.lifeboat.investigator;

/** The one HTTP call a live model makes; tests pass a transport that never leaves the JVM. */
@FunctionalInterface
public interface HttpTransport {

    String post(String url, String apiKey, String body);
}
