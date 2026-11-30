// Service worker MINIMAL de l'espace animateur : il reçoit une notification push et l'affiche,
// et un toucher dessus ouvre l'espace. Rien d'autre — pas de gestionnaire `fetch`, pas de cache,
// pas de hors-ligne : sans lui l'espace se comporte exactement comme avant.
// Le message est chiffré de bout en bout jusqu'ici ; il porte un titre, une ligne et l'adresse
// de l'espace de la personne, jamais un nom (voir PushKind côté serveur).

self.addEventListener('push', (event) => {
  let message = {};
  try {
    message = event.data ? event.data.json() : {};
  } catch {
    message = {};
  }
  const text = (value) => (typeof value === 'string' ? value : '');
  // Navigateurs : toute réception doit afficher quelque chose (userVisibleOnly).
  event.waitUntil(
    self.registration.showNotification(text(message.title) || 'Planning', {
      body: text(message.body),
      tag: text(message.tag) || undefined,
      icon: '/api/branding/icone/192',
      data: { url: text(message.url) },
    }),
  );
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  // Seulement une adresse de cette origine : le contenu vient d'un message, il ne mène pas ailleurs.
  let target = new URL('/', self.location.origin);
  try {
    const wanted = new URL(event.notification.data?.url || '/', self.location.origin);
    if (wanted.origin === self.location.origin) {
      target = wanted;
    }
  } catch {
    // Adresse illisible : l'accueil.
  }
  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((windows) => {
      const open = windows.find((client) => client.url === target.href && 'focus' in client);
      return open ? open.focus() : self.clients.openWindow(target.href);
    }),
  );
});
