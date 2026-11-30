package dev.sylvain.planning.service.push;

/** What a push service answered to one message, reduced to what the sender does next. */
public enum PushOutcome {
    /** Accepted for delivery (2xx). */
    DELIVERED,
    /** The subscription no longer exists (404, 410): it is deleted at the first such answer. */
    GONE,
    /** Worth another try: the service was unreachable, throttling (429) or failing (5xx). */
    TRANSIENT,
    /**
     * Worth another try, but the service did not answer in time: a device that does this twice running
     * is withdrawn like an expired one, since it holds a worker for the whole wait each time.
     */
    TIMED_OUT,
    /** Refused for good by the service (400, 401, 403, 413…): a retry would be refused alike. */
    REFUSED,
    /** The address the browser gave is not one a server may call (internal, not https): never contacted. */
    FORBIDDEN
}
