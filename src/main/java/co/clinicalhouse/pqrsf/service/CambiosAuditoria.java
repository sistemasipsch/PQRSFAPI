package co.clinicalhouse.pqrsf.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Arma el detalle (JSON) de una acción para la auditoría, con los cambios realizados:
 * <pre>{ "usuario": "x@y.co", "cambios": { "Cargo": { "antes": "Auxiliar", "despues": "Jefe" } } }</pre>
 * El panel de Auditoría muestra cada cambio como «Campo: antes → después».
 */
public final class CambiosAuditoria {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final Map<String, Object> datos = new LinkedHashMap<>();
    private final Map<String, Map<String, Object>> cambios = new LinkedHashMap<>();

    /** Dato de contexto (quién, qué registro…), no es un cambio. */
    public CambiosAuditoria dato(String clave, Object valor) {
        if (valor != null) datos.put(clave, valor);
        return this;
    }

    /** Registra el cambio solo si el valor realmente cambió. Vacío y null cuentan igual. */
    public CambiosAuditoria cambio(String campo, Object antes, Object despues) {
        Object a = vacioANull(antes);
        Object d = vacioANull(despues);
        if (!Objects.equals(a, d)) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("antes", a);
            c.put("despues", d);
            cambios.put(campo, c);
        }
        return this;
    }

    public boolean hayCambios() {
        return !cambios.isEmpty();
    }

    public String json() {
        Map<String, Object> todo = new LinkedHashMap<>(datos);
        if (!cambios.isEmpty()) todo.put("cambios", cambios);
        try {
            return JSON.writeValueAsString(todo);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    private static Object vacioANull(Object v) {
        return v instanceof String s && s.isBlank() ? null : v;
    }
}
