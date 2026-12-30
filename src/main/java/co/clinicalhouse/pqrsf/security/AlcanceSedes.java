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
 *   <li>Super Administrador, o rol con ese permiso en «todas las sedes»: todas ({@code null} = sin restricción).</li>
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

    /** Sedes en las que el usuario de la sesión tiene el permiso (o el más amplio de varios), en minúsculas; {@code null} si en todas. */
    public Set<String> de(Authentication auth, Permiso... alguno) {
        if (auth == null) return Set.of();
        Usuario u = usuarioRepository.findByCorreo(auth.getName()).orElse(null);
        if (u == null) return Set.of();
        if (java.util.Arrays.stream(alguno).anyMatch(p -> permisos.enTodasLasSedes(u.getRol(), p))) {
            return null;
        }
        return u.getSedes().stream().map(AlcanceSedes::clave).collect(Collectors.toUnmodifiableSet());
    }

    /** ¿El registro (de la sede indicada) está dentro del alcance? */
    public static boolean visible(Set<String> alcance, String sede) {
        return alcance == null || sinSede(sede) || alcance.contains(clave(sede));
    }

    /** Lanza 403 si el registro es de una sede que el usuario no ve. */
    /** ¿Tiene el permiso en esa sede? */
    public boolean puede(Authentication auth, Permiso permiso, String sede) {
        return usuarioRepository.findByCorreo(auth.getName()).filter(u -> permisos.permisosDe(u).contains(permiso)).isPresent()
                && visible(de(auth, permiso), sede);
    }

    public void exigir(Authentication auth, Permiso permiso, String sede) {
        if (!visible(de(auth, permiso), sede)) {
            throw new AccessDeniedException("Esta solicitud pertenece a una sede que usted no tiene asignada.");
        }
    }

    /**
     * Para cambiar algo que vale en varias sedes (un área) o en todas (un modal general: lista vacía): el permiso debe alcanzar
     * a todas ellas, no solo a una.
     */
    public void exigirTodas(Authentication auth, Permiso permiso, java.util.Collection<String> afectadas) {
        Set<String> alcance = de(auth, permiso);
        if (alcance == null) return;
        if (afectadas == null || afectadas.isEmpty() || !afectadas.stream().allMatch(s -> s != null && alcance.contains(clave(s)))) {
            throw new SecurityException("Su permiso es solo para sus sedes y esto aplica también en otras.");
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
