package cl.biosur.usuarios.service;

import cl.biosur.usuarios.dto.ActualizarPerfilRequest;
import cl.biosur.usuarios.dto.RecuperarPasswordRequest;
import cl.biosur.usuarios.dto.RegistroUsuarioRequest;
import cl.biosur.usuarios.model.RolUsuario;
import cl.biosur.usuarios.model.Usuario;
import cl.biosur.usuarios.repository.UsuarioRepository;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;

/**
 * Servicio de negocio para gestión de usuarios y validación corporativa de acceso.
 * Aplica denegación por defecto y asignación de rol por menor privilegio.
 */
@Service
public class UsuarioService {

    private static final Set<String> DOMINIOS_AUTORIZADOS = Set.of(
            "operario.biosur.cl",
            "biosur.cl",
            "operaciones.biosur.cl",
            "administracion.biosur.cl"
    );

    private static final int PBKDF2_ITERATIONS = 65536;
    private static final int PBKDF2_KEY_LENGTH = 256;
    private static final int SALT_LENGTH_BYTES = 16;

    private final UsuarioRepository usuarioRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    public UsuarioService(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    /**
     * Valida el dominio del correo y asigna el rol correspondiente según menor privilegio.
     */
    public RolUsuario resolverRolCorporativo(String emailRaw) {
        if (emailRaw == null || emailRaw.isBlank()) {
            throw new IllegalArgumentException("El correo electrónico no puede estar vacío");
        }
        String emailLimpio = emailRaw.trim().toLowerCase();
        String[] partes = emailLimpio.split("@");
        if (partes.length != 2 || partes[0].isBlank() || partes[1].isBlank()) {
            throw new IllegalArgumentException("Estructura de correo electrónico no válida");
        }
        String dominio = partes[1];
        if (!DOMINIOS_AUTORIZADOS.contains(dominio)) {
            throw new IllegalArgumentException("Acceso denegado por defecto: dominio @" + dominio + " no autorizado");
        }
        return switch (dominio) {
            case "operario.biosur.cl" -> RolUsuario.OPERARIO_TERRENO;
            case "biosur.cl" -> RolUsuario.SUPERVISOR_TERRENO;
            case "operaciones.biosur.cl" -> RolUsuario.JEFE_OPERACIONES;
            case "administracion.biosur.cl" -> RolUsuario.ADMINISTRADOR;
            default -> throw new IllegalArgumentException("Acceso denegado por defecto: dominio @" + dominio + " no autorizado");
        };
    }

    /**
     * Sobrecarga compatible con llamadas existentes sin contraseña.
     */
    public Usuario autenticarORegistrar(String emailRaw, String nombreOpcional) {
        return autenticarORegistrar(emailRaw, nombreOpcional, null);
    }

    /**
     * Autentica un usuario por correo corporativo y valida contraseña si la cuenta posee clave registrada.
     */
    public Usuario autenticarORegistrar(String emailRaw, String nombreOpcional, String password) {
        RolUsuario rolAsignado = resolverRolCorporativo(emailRaw);
        String emailLimpio = emailRaw.trim().toLowerCase();

        Optional<Usuario> existente = usuarioRepository.findById(emailLimpio);
        if (existente.isPresent()) {
            Usuario usuario = existente.get();
            if (!usuario.isActivo()) {
                throw new IllegalStateException("La cuenta corporativa se encuentra desactivada");
            }
            if (usuario.getPasswordHash() != null && !usuario.getPasswordHash().isBlank()) {
                if (password == null || password.isBlank() || !verificarPassword(password, usuario.getPasswordHash())) {
                    throw new IllegalStateException("Credenciales inválidas: contraseña incorrecta");
                }
            }
            return usuario;
        }

        String nombreFinal = (nombreOpcional != null && !nombreOpcional.isBlank())
                ? nombreOpcional.trim()
                : formatearNombreDesdeCorreo(emailLimpio);

        Usuario nuevoUsuario = new Usuario(emailLimpio, nombreFinal, rolAsignado, true);
        if (password != null && !password.isBlank()) {
            validarPoliticaPassword(password);
            nuevoUsuario.setPasswordHash(generarHashPassword(password));
        }
        return usuarioRepository.save(nuevoUsuario);
    }

    /**
     * Registra un usuario corporativo nuevo con rol validado y contraseña cifrada.
     */
    public Usuario registrarUsuario(RegistroUsuarioRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Los datos de registro son obligatorios");
        }

        RolUsuario rolPorDominio = resolverRolCorporativo(request.getEmail());
        String emailLimpio = request.getEmail().trim().toLowerCase();

        if (usuarioRepository.existsById(emailLimpio)) {
            throw new IllegalStateException("Ya existe una cuenta registrada con el correo " + emailLimpio);
        }

        String nombreLimpio = validarNombre(request.getNombre());
        validarPoliticaPassword(request.getPassword());

        RolUsuario rolFinal = resolverRolRegistro(request.getRol(), rolPorDominio);

        Usuario nuevoUsuario = new Usuario(emailLimpio, nombreLimpio, rolFinal, true);
        nuevoUsuario.setPasswordHash(generarHashPassword(request.getPassword()));
        nuevoUsuario.setTelefono(normalizarTextoOpcional(request.getTelefono()));
        nuevoUsuario.setZonaOperativa(normalizarTextoOpcional(request.getZonaOperativa()));

        return usuarioRepository.save(nuevoUsuario);
    }

    /**
     * Restablece la contraseña de una cuenta corporativa activa existente.
     */
    public Usuario recuperarPassword(RecuperarPasswordRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Los datos de recuperación son obligatorios");
        }

        resolverRolCorporativo(request.getEmail());
        String emailLimpio = request.getEmail().trim().toLowerCase();

        validarPoliticaPassword(request.getNuevaPassword());
        if (request.getConfirmarPassword() == null
                || !request.getNuevaPassword().equals(request.getConfirmarPassword())) {
            throw new IllegalArgumentException("Las contraseñas ingresadas no coinciden");
        }

        Usuario usuario = usuarioRepository.findById(emailLimpio)
                .orElseThrow(() -> new NoSuchElementException("No existe una cuenta registrada con el correo " + emailLimpio));

        if (!usuario.isActivo()) {
            throw new IllegalStateException("La cuenta corporativa se encuentra desactivada");
        }

        usuario.setPasswordHash(generarHashPassword(request.getNuevaPassword()));
        return usuarioRepository.save(usuario);
    }

    /**
     * Modifica los datos editables del perfil de un usuario corporativo activo.
     */
    public Usuario actualizarPerfil(ActualizarPerfilRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Los datos del perfil son obligatorios");
        }

        resolverRolCorporativo(request.getEmail());
        String emailLimpio = request.getEmail().trim().toLowerCase();
        String nombreLimpio = validarNombre(request.getNombre());

        Usuario usuario = usuarioRepository.findById(emailLimpio)
                .orElseThrow(() -> new NoSuchElementException("No existe una cuenta registrada con el correo " + emailLimpio));

        if (!usuario.isActivo()) {
            throw new IllegalStateException("La cuenta corporativa se encuentra desactivada");
        }

        usuario.setNombre(nombreLimpio);
        usuario.setTelefono(normalizarTextoOpcional(request.getTelefono()));
        usuario.setZonaOperativa(normalizarTextoOpcional(request.getZonaOperativa()));

        return usuarioRepository.save(usuario);
    }

    public List<Usuario> listarTodos() {
        return usuarioRepository.findAll();
    }

    public List<Usuario> listarPorRol(RolUsuario rol) {
        return usuarioRepository.findByRol(rol);
    }

    public Optional<Usuario> buscarPorEmail(String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        return usuarioRepository.findById(email.trim().toLowerCase());
    }

    public Usuario guardarUsuario(Usuario usuario) {
        RolUsuario rolResuelto = resolverRolCorporativo(usuario.getEmail());
        usuario.setEmail(usuario.getEmail().trim().toLowerCase());
        usuario.setRol(rolResuelto);
        return usuarioRepository.save(usuario);
    }

    public boolean eliminarUsuario(String email) {
        if (email == null || email.isBlank()) {
            return false;
        }
        String emailLimpio = email.trim().toLowerCase();
        if (!usuarioRepository.existsById(emailLimpio)) {
            return false;
        }
        usuarioRepository.deleteById(emailLimpio);
        return true;
    }

    public boolean verificarPassword(String rawPassword, String storedHash) {
        if (rawPassword == null || storedHash == null || !storedHash.contains(":")) {
            return false;
        }
        String[] partes = storedHash.split(":", 2);
        byte[] salt = Base64.getDecoder().decode(partes[0]);
        byte[] hashEsperado = Base64.getDecoder().decode(partes[1]);
        byte[] hashCalculado = derivarHash(rawPassword, salt);
        return MessageDigest.isEqual(hashEsperado, hashCalculado);
    }

    private RolUsuario resolverRolRegistro(RolUsuario rolSolicitado, RolUsuario rolPorDominio) {
        if (rolSolicitado == null) {
            return rolPorDominio;
        }
        if (nivelPrivilegio(rolSolicitado) > nivelPrivilegio(rolPorDominio)) {
            throw new IllegalArgumentException(
                    "El rol " + rolSolicitado.name()
                            + " requiere un correo corporativo @" + rolSolicitado.getDominioAutorizado()
            );
        }
        return rolSolicitado;
    }

    private int nivelPrivilegio(RolUsuario rol) {
        return switch (rol) {
            case OPERARIO_TERRENO -> 1;
            case SUPERVISOR_TERRENO -> 2;
            case JEFE_OPERACIONES -> 3;
            case ADMINISTRADOR -> 4;
        };
    }

    private String validarNombre(String nombreRaw) {
        if (nombreRaw == null || nombreRaw.isBlank()) {
            throw new IllegalArgumentException("El nombre completo es obligatorio");
        }
        String limpio = nombreRaw.trim();
        if (limpio.length() < 3) {
            throw new IllegalArgumentException("El nombre completo debe tener al menos 3 caracteres");
        }
        return limpio;
    }

    private void validarPoliticaPassword(String password) {
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("La contraseña debe tener al menos 8 caracteres");
        }
        boolean tieneMayuscula = password.chars().anyMatch(Character::isUpperCase);
        boolean tieneMinuscula = password.chars().anyMatch(Character::isLowerCase);
        boolean tieneDigito = password.chars().anyMatch(Character::isDigit);
        if (!tieneMayuscula || !tieneMinuscula || !tieneDigito) {
            throw new IllegalArgumentException(
                    "La contraseña debe incluir al menos una mayúscula, una minúscula y un número"
            );
        }
    }

    private String generarHashPassword(String rawPassword) {
        byte[] salt = new byte[SALT_LENGTH_BYTES];
        secureRandom.nextBytes(salt);
        byte[] hash = derivarHash(rawPassword, salt);
        return Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(hash);
    }

    private byte[] derivarHash(String rawPassword, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(
                    rawPassword.toCharArray(),
                    salt,
                    PBKDF2_ITERATIONS,
                    PBKDF2_KEY_LENGTH
            );
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return skf.generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Error interno al cifrar la contraseña", e);
        }
    }

    private String normalizarTextoOpcional(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        return valor.trim();
    }

    private String formatearNombreDesdeCorreo(String emailLimpio) {
        String localPart = emailLimpio.split("@")[0].replace(".", " ");
        String[] palabras = localPart.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String p : palabras) {
            if (!p.isBlank()) {
                sb.append(Character.toUpperCase(p.charAt(0)))
                  .append(p.substring(1))
                  .append(" ");
            }
        }
        return sb.toString().trim();
    }
}