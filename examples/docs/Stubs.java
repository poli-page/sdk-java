// Stand-ins for the metrics and error-tracking libraries some snippets report to.
// Compiled next to every example of this directory; no page shows them.
class Metrics {
    Counter counter(String name) {
        return new Counter();
    }

    static class Counter {
        Counter tag(String key, String value) {
            return this;
        }

        void increment() {}
    }
}

class Sentry {
    void captureException(Throwable error) {}
}
