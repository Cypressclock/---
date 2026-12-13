import net from 'node:net';

const listenPort = Number(process.env.DB_TUNNEL_PORT || 13306);
const targetPort = Number(process.env.DB_TARGET_PORT || 3306);
const targetHost = process.env.DB_TARGET_HOST || '127.0.0.1';

const server = net.createServer((client) => {
  const upstream = net.connect(targetPort, targetHost);
  client.pipe(upstream).pipe(client);
  const close = () => {
    client.destroy();
    upstream.destroy();
  };
  client.on('error', close);
  upstream.on('error', close);
  client.on('close', () => upstream.destroy());
  upstream.on('close', () => client.destroy());
});

server.listen(listenPort, '0.0.0.0', () => {
  console.log(`DB tunnel ${listenPort} -> ${targetHost}:${targetPort}`);
});
