package cl.biosur.usuarios.model;

/**
 * Roles operativos autorizados dentro de Biosur Terreno según principio de menor privilegio.
 */
public enum RolUsuario {
    OPERARIO_TERRENO("Operario de terreno", "operario.biosur.cl"),
    SUPERVISOR_TERRENO("Supervisor de terreno", "biosur.cl"),
    JEFE_OPERACIONES("Jefe de operaciones", "operaciones.biosur.cl"),
    ADMINISTRADOR("Administración central", "administracion.biosur.cl");

    private final String titulo;
    private final String dominioAutorizado;

    RolUsuario(String titulo, String dominioAutorizado) {
        this.titulo = titulo;
        this.dominioAutorizado = dominioAutorizado;
    }

    public String getTitulo() { return titulo; }
    public String getDominioAutorizado() { return dominioAutorizado; }
}