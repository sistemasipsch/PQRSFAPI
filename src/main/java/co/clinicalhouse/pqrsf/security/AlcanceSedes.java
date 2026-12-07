package co.clinicalhouse.pqrsf.security;

import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Qué sedes puede ver cada usuario en las bandejas (PQRSF, reintegros, encuestas), los contadores y los reportes.
 * <ul>
 *   <li>Super Administrador o cargo con {@link Permiso#VER_TODAS_SEDES}: todas ({@code null} = sin restricción).</li>
 *   <li>Los demás: solo las sedes asignadas a su usuario (una o varias).</li>
 *   <li>Lo que no tiene sede («Sin sede») lo ven todos, para que alguien se lo asigne a una sede.</li>
 * </ul>
 */
@Component
public class AlcanceSedes {

    private final UsuarioRepository usuarioRepository;
    private final PermisoService permisos;

    public AlcanceSedes(UsuarioRepository usuarioRepository, PermisoService permisos) {
        this.usuarioRepository = usuarioRepository;
        this.permisos = permisos;
    }

    /** Sedes que ve el usuario de la sesión, en minúsculas; {@code null} si ve todas. */
    public Set<String> de(Authentication auth) {
        if (auth == null) return Set.of();
        Usuario u = usuarioRepository.findByCorreo(auth.getName()).orElse(null);
        if (u == null) return Set.of();
        if (PermisoService.SUPER_ADMIN.equalsIgnoreCase(u.getRol())
                || permisos.permisosDe(u).contains(Permiso.VER_TODAS_SEDES)) {
            return null;
        }
        return u.getSedes().stream().map(AlcanceSedes::clave).collect(Collectors.toUnmodifiableSet());
    }

    /** ¿El registro (de la sede indicada) está dentro del alcance? */
    public static boolean visible(Set<String> alcance, String sede) {
        return alcance == null || sinSede(sede) || alcance.contains(clave(sede));
    }

    /** Lanza 403 si el registro es de una sede que el usuario no ve. */
    public void exigir(Authentication auth, String sede) {
        if (!visible(de(auth), sede)) {
            throw new AccessDeniedException("Esta solicitud pertenece a una sede que usted no tiene asignada.");
        }
    }

    /** Condición para las consultas: «sin sede» o una de las sedes del alcance; {@code null} si no hay restricción. */
    public static Predicate predicado(CriteriaBuilder cb, Expression<String> sede, Set<String> alcance) {
        if (alcance == null) return null;
        Predicate libre = cb.or(cb.isNull(sede), cb.equal(cb.trim(sede), ""));
        return alcance.isEmpty() ? libre : cb.or(libre, cb.lower(sede).in(alcance));
    }

    private static boolean sinSede(String sede) {
        return sede == null || sede.isBlank();
    }

    private static String clave(String sede) {
        return sede.trim().toLowerCase(Locale.ROOT);
    }
}
