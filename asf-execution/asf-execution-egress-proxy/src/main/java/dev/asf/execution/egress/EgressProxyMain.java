package dev.asf.execution.egress;

import java.util.HashSet;

/**
 * {@code java -jar egress-proxy.jar <port> <lifetime seconds> [host[:port]]...}. Ends by itself when the lifetime
 * is over, like the sandbox it serves.
 */
public final class EgressProxyMain {

    private EgressProxyMain() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("usage: <port> <lifetime seconds> [host[:port]]...");
            System.exit(2);
        }
        var allowed = new HashSet<EgressProxy.Destination>();
        for (var i = 2; i < args.length; i++) {
            allowed.add(EgressProxy.Destination.parse(args[i]));
        }
        var proxy = new EgressProxy(allowed, System.out);
        proxy.start(Integer.parseInt(args[0]));
        Thread.sleep(Long.parseLong(args[1]) * 1000);
        proxy.close();
        System.exit(0);
    }
}
