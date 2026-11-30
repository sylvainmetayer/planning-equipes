package dev.sylvain.planning.testing;

import dev.sylvain.planning.service.notification.Notification;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Records every fired {@link Notification}, so a test reads the facts a service announced. */
@ApplicationScoped
public class NotificationSpy {

    private final List<Notification> fired = new CopyOnWriteArrayList<>();

    void on(@Observes Notification notification) {
        fired.add(notification);
    }

    public void clear() {
        fired.clear();
    }

    /** The fired notifications of the given type, in order. */
    public <T extends Notification> List<T> of(Class<T> type) {
        return fired.stream().filter(type::isInstance).map(type::cast).toList();
    }
}
