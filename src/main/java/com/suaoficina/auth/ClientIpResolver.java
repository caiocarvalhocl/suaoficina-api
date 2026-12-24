package com.suaoficina.auth;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ClientIpResolver {
    @Value("${app.security.trust-forwarded-headers:false}")
    private boolean trustForwardedHeaders;

    public String clientIp(HttpServletRequest request) {
        if (trustForwardedHeaders) {
            String forwarded = null;
            var headers = request.getHeaders("X-Forwarded-For");
            while (headers != null && headers.hasMoreElements()) {
                forwarded = headers.nextElement();
            }
            if (forwarded != null && !forwarded.isBlank()) {
                String last = forwarded.substring(forwarded.lastIndexOf(',') + 1).trim();
                String valid = literalAddress(last);
                if (valid != null) {
                    return valid;
                }
            }
        }
        return request.getRemoteAddr();
    }

    private String literalAddress(String value) {
        if (value.isEmpty() || value.length() > 45) {
            return null;
        }
        if (!value.contains(":")) {
            if (!value.matches("(0|[1-9][0-9]{0,2})(\\.(0|[1-9][0-9]{0,2})){3}")) {
                return null;
            }
            for (String octet : value.split("\\.")) {
                if (Integer.parseInt(octet) > 255) {
                    return null;
                }
            }
            return value;
        }
        if (!value.matches("[0-9a-fA-F:.]+")) {
            return null;
        }
        try {
            return InetAddress.getByName(value).getHostAddress();
        } catch (UnknownHostException ex) {
            return null;
        }
    }
}
