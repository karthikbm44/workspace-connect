package com.workspaceconnect.attendance;

import com.workspaceconnect.config.AppProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Decides whether a request came from the office network by comparing the caller's IP address with the
 * configured CIDR ranges. Only the boolean result is kept; addresses are never stored or logged.
 */
@Service
public class OfficeNetworkService {

    private record Cidr(byte[] network, int prefix) {
    }

    private final List<Cidr> ranges = new ArrayList<>();
    private final boolean trustForwardedFor;

    public OfficeNetworkService(AppProperties props) {
        AppProperties.OfficeNetwork cfg = props.officeNetwork();
        this.trustForwardedFor = cfg != null && cfg.trustForwardedFor();
        if (cfg != null && cfg.allowedCidrs() != null) {
            for (String raw : cfg.allowedCidrs()) {
                if (raw != null && !raw.isBlank()) {
                    ranges.add(parse(raw.trim()));
                }
            }
        }
    }

    public boolean isConfigured() {
        return !ranges.isEmpty();
    }

    /** @return TRUE/FALSE, or null when the check is not configured or the address cannot be determined */
    public Boolean check(HttpServletRequest request) {
        if (!isConfigured()) {
            return null;
        }
        String ip = clientIp(request);
        return ip == null ? null : isAllowed(ip);
    }

    String clientIp(HttpServletRequest request) {
        if (trustForwardedFor) {
            String xff = request.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                // The last entry is the one appended by our own proxy; earlier entries can be forged by the client.
                String[] parts = xff.split(",");
                return parts[parts.length - 1].trim();
            }
        }
        return request.getRemoteAddr();
    }

    public boolean isAllowed(String ip) {
        byte[] addr = toBytes(ip);
        if (addr == null) {
            return false;
        }
        for (Cidr c : ranges) {
            if (matches(c, addr)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matches(Cidr c, byte[] addr) {
        if (c.network().length != addr.length) {
            return false;
        }
        int fullBytes = c.prefix() / 8;
        for (int i = 0; i < fullBytes; i++) {
            if (c.network()[i] != addr[i]) {
                return false;
            }
        }
        int rem = c.prefix() % 8;
        if (rem == 0) {
            return true;
        }
        int mask = 0xFF << (8 - rem) & 0xFF;
        return (c.network()[fullBytes] & mask) == (addr[fullBytes] & mask);
    }

    private static Cidr parse(String cidr) {
        String[] p = cidr.split("/");
        byte[] net = toBytes(p[0]);
        if (net == null) {
            throw new IllegalStateException("Invalid office network address: " + cidr);
        }
        int prefix = p.length > 1 ? Integer.parseInt(p[1]) : net.length * 8;
        if (prefix < 0 || prefix > net.length * 8) {
            throw new IllegalStateException("Invalid office network prefix: " + cidr);
        }
        return new Cidr(net, prefix);
    }

    /** Parses a literal IP address only (no DNS lookups). IPv4-mapped IPv6 is normalised to IPv4. */
    private static byte[] toBytes(String ip) {
        if (ip == null || ip.isBlank() || !ip.matches("[0-9a-fA-F:.%]+")) {
            return null;
        }
        try {
            return InetAddress.getByName(ip.trim()).getAddress();
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
