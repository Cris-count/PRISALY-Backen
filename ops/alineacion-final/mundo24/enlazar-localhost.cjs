// DC-DIA-INTEGRACION-05 · Precarga para Wilbur (node -r ./enlazar-localhost.cjs dist/index.js ...).
// Wilbur (UE5.8-0.1.0) no tiene opción de enlace y escucha en todas las interfaces; en este equipo el cortafuegos permite
// Node.js en redes públicas. Esta precarga fuerza 127.0.0.1 en todos los servidores TCP sin modificar el código de Epic.
// El vídeo WebRTC va directo entre Unreal y el navegador (no pasa por Wilbur), así que basta con la señalización local.
'use strict';
const net = require('net');
const listenOriginal = net.Server.prototype.listen;
net.Server.prototype.listen = function (...args) {
  if (typeof args[0] === 'number' || (typeof args[0] === 'string' && /^\d+$/.test(args[0]))) {
    // listen(port[, host][, backlog][, cb]): se sustituye o inserta el host.
    if (typeof args[1] === 'string') args[1] = '127.0.0.1';
    else args.splice(1, 0, '127.0.0.1');
  } else if (args[0] && typeof args[0] === 'object' && args[0].port !== undefined) {
    args[0] = { ...args[0], host: '127.0.0.1' };
  }
  return listenOriginal.apply(this, args);
};
