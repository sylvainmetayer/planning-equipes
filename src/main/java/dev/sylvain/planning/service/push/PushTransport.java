package dev.sylvain.planning.service.push;

/** What sends one encrypted message to a push service: the real one is {@link WebPushSender}, the tests' records. */
public interface PushTransport {

    /**
     * @param address the subscription's endpoint, in clear
     * @param p256dh  the browser's public key, 65 octets
     * @param auth    the browser's authentication secret, 16 octets
     * @param payload the message, in clear
     */
    PushOutcome send(String address, byte[] p256dh, byte[] auth, byte[] payload);
}
