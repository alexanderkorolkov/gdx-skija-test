package io.github.alexanderkorolkov.text.filters;

/** A text effect that can be copied before a field takes ownership of it. */
public interface TextFilter extends AutoCloseable {
    /**
     * Creates an independent copy of this filter.
     *
     * @return a new filter with the same configuration and independently owned resources.
     */
    TextFilter clone();

    /** Releases native resources, when the filter owns any. */
    @Override
    default void close() {
    }
}
