package it.northleap.backend.services;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.stream.Stream;

// Quali indirizzi il server può contattare per conto di un utente (webhook dei workflow, caselle IMAP): solo quelli di
// Internet. Tutto il resto è la rete di casa: database, router, metadata del cloud. Gli intervalli vengono dai registri IANA
// "special-purpose address". IPv4: si toglie ciò che è riservato. IPv6: si ammette solo 2000::/3, che lascia già fuori
// loopback, ULA, link-local, IPv4 mappati e NAT64, e da lì si tolgono documentazione e tunnel che incapsulano un IPv4
public final class PublicAddresses {

    private static final List<Cidr> RESERVED_V4 = cidrs("0.0.0.0/8", "10.0.0.0/8", "100.64.0.0/10", "127.0.0.0/8",
            "169.254.0.0/16", "172.16.0.0/12", "192.0.0.0/24", "192.0.2.0/24", "192.88.99.0/24", "192.168.0.0/16",
            "198.18.0.0/15", "198.51.100.0/24", "203.0.113.0/24", "224.0.0.0/4", "240.0.0.0/4",
            // servizi di piattaforma di Azure: sembra pubblico, ma risponde solo dall'interno di una VM
            "168.63.129.16/32");
    private static final Cidr GLOBAL_V6 = Cidr.parse("2000::/3");
    private static final List<Cidr> RESERVED_V6 = cidrs("2001::/23", "2001:db8::/32", "2002::/16", "3fff::/20");

    private PublicAddresses() { }

    public static boolean isPublic(InetAddress address) {
        byte[] a = address.getAddress();
        if (a.length == 4) return RESERVED_V4.stream().noneMatch(c -> c.contains(a));
        return GLOBAL_V6.contains(a) && RESERVED_V6.stream().noneMatch(c -> c.contains(a));
    }

    private static List<Cidr> cidrs(String... all) {
        return Stream.of(all).map(Cidr::parse).toList();
    }

    private record Cidr(byte[] network, int bits) {

        // solo indirizzi letterali: getByName non interroga il DNS
        static Cidr parse(String s) {
            int slash = s.indexOf('/');
            try {
                return new Cidr(InetAddress.getByName(s.substring(0, slash)).getAddress(), Integer.parseInt(s.substring(slash + 1)));
            } catch (UnknownHostException e) {
                throw new IllegalArgumentException(s, e);
            }
        }

        boolean contains(byte[] a) {
            for (int i = 0; i < bits; i++) {
                int mask = 0x80 >> (i % 8);
                if ((a[i / 8] & mask) != (network[i / 8] & mask)) return false;
            }
            return true;
        }
    }
}
