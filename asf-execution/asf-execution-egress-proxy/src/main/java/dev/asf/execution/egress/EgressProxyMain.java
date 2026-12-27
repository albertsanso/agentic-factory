package dev.asf.execution.egress;

import java.time.Duration;
import java.util.HashSet;

/**
 * {@code java -jar egress-proxy.jar [--witness=<port>] <port> <lifetime seconds> [host[:port]]...} runs the proxy,
 * which ends by itself when the lifetime is over, like the sandbox it serves. With {@code --witness} it also listens
 * on that port and does nothing there, for the check of the network.
 *
 * <p>{@code java -jar egress-proxy.jar check <proxy host> <port> <witness port> <node host> <node port>} tries the
 * network rules from inside a sandbox, and exits with 1 if they are not in effect.
 *
 * <p>{@code java -jar egress-proxy.jar door <application host> <port>} passes requests from the standard input to an
 * application and its answers to the standard output, until the input ends.
 */
public final class EgressProxyMain {

    private static final String WITNESS = "--witness=";

    private EgressProxyMain() {}

    public static void main(String[] args) throws Exception {
        if (args.length == 3 && args[0].equals("door")) {
            new Door(args[1], Integer.parseInt(args[2])).serve(System.in, System.out);
            System.exit(0);
        }
        if (args.length == 6 && args[0].equals("check")) {
            var failure = NetworkCheck.run(
                    new NetworkCheck.Target(args[1], Integer.parseInt(args[2])),
                    new NetworkCheck.Target(args[1], Integer.parseInt(args[3])),
                    new NetworkCheck.Target(args[4], Integer.parseInt(args[5])),
                    Duration.ofSeconds(30),
                    Duration.ofSeconds(3));
            failure.ifPresent(System.err::println);
            System.exit(failure.isPresent() ? 1 : 0);
        }
        var witness = args.length > 0 && args[0].startsWith(WITNESS)
                ? Integer.parseInt(args[0].substring(WITNESS.length()))
                : null;
        var first = witness == null ? 0 : 1;
        if (args.length < first + 2) {
            System.err.println("usage: [--witness=<port>] <port> <lifetime seconds> [host[:port]]...");
            System.exit(2);
        }
        var allowed = new HashSet<EgressProxy.Destination>();
        for (var i = first + 2; i < args.length; i++) {
            allowed.add(EgressProxy.Destination.parse(args[i]));
        }
        var proxy = new EgressProxy(allowed, System.out);
        proxy.start(Integer.parseInt(args[first]));
        if (witness != null) {
            proxy.witness(witness);
        }
        Thread.sleep(Long.parseLong(args[first + 1]) * 1000);
        proxy.close();
        System.exit(0);
    }
}
