import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.ServerSocketChannel;

public class Server {

  public static void main(String[] arguments) throws Exception {
    String kind = arguments[0];
    if (kind.equals("http")) {
      int status = Integer.parseInt(arguments[2]);
      HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), Integer.parseInt(
          arguments[1])), 0);
      server.createContext("/", exchange -> {
        byte[] body = System.getenv().getOrDefault("GREETING", "hello").getBytes();
        exchange.sendResponseHeaders(status, status == 204 ? -1 : body.length);
        if (status != 204) {
          exchange.getResponseBody().write(body);
        }
        exchange.close();
      });
      server.start();
    } else {
      ServerSocketChannel channel = kind.equals("tcp") ? ServerSocketChannel.open().bind(new InetSocketAddress(
          InetAddress.getLoopbackAddress(), Integer.parseInt(arguments[1])))
          : ServerSocketChannel.open(StandardProtocolFamily.UNIX).bind(UnixDomainSocketAddress.of(arguments[1]));
      Thread.ofPlatform().start(() -> {
        try {
          while (true) {
            channel.accept().close();
          }
        } catch (IOException e) {
          System.exit(4);
        }
      });
    }
    System.out.println("listening on " + kind);
    long lifetimeSeconds = Long.parseLong(arguments[arguments.length - 1]);
    if (lifetimeSeconds > 0) {
      Thread.sleep(lifetimeSeconds * 1000);
      System.exit(3);
    }
  }
}
