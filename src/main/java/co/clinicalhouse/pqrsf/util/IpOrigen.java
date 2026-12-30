package co.clinicalhouse.pqrsf.util;

import jakarta.servlet.http.HttpServletRequest;

/** Dirección desde la que llega una petición (detrás del proxy viene en X-Forwarded-For). */
public final class IpOrigen {

    /** Una IPv6 completa ocupa 45 caracteres. La cabecera la escribe el cliente: se recorta para que siempre quepa. */
    private static final int MAXIMO = 45;

    private IpOrigen() {}

    public static String de(HttpServletRequest request) {
        String xf = request.getHeader("X-Forwarded-For");
        String ip = xf != null && !xf.isEmpty() ? xf.split(",", 2)[0].trim() : request.getRemoteAddr();
        return ip != null && ip.length() > MAXIMO ? ip.substring(0, MAXIMO) : ip;
    }
}
