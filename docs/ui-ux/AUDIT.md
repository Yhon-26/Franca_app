# Franca 0.3.0 · revisión inicial

Base 065291a, rama estabilizar-franca-0.3.0 limpia. Hogares peruanos que registran y revisan soles en sesiones breves. Una actividad principal con Scaffold, pestañas y SaveableStateHolder, hojas y diálogos, además de entradas desde notificaciones, widget, voz y comprobantes. Compose BOM 2026.09.00, Material 3, Activity, Lifecycle, Room, SQLCipher, DataStore, ML Kit, WorkManager y Google Auth. SDK 26–37, objetivo 36. Se conserva el enrutamiento propio.

## Heurísticas de Nielsen aplicadas al código

1. Estado visible. FrancaSkeleton y MovementFeedbackHost ya diferencian espera y guardado. La barra cambia de geometría y oculta destinos P2.
2. Lenguaje. Money conserva soles y lectura hablada. Hay nombres técnicos en ajustes e inteligencia P3.
3. Control. Atrás solo intercepta Ajustes y detalles específicos en la raíz. Desde el historial de una cuenta puede abandonar la actividad P1.
4. Consistencia. Botones redondos, superficies azules, sombras y radios distintos compiten P3.
5. Prevención. Conservar confirmaciones de restauración y descarte, revisión de pagos y las guardas de guardado. No adelantar el éxito.
6. Reconocimiento. El nombre inactivo de cada pestaña requiere recordar iconos P2.
7. Eficiencia. Registro a un toque, pulsación larga para atajos. La ruta Ver todos solo limpia cuenta y puede conservar un intervalo del resumen P1.
8. Minimalismo. Inicio usa dos degradados, trama y puntos. Cuentas usa otro degradado y morado P3.
9. Recuperación. Carga inicial ofrece reintento, pero la columna centrada no desplaza con poco alto P2.
10. Ayuda. Revisar el vacío de historial, los permisos y las condiciones de contraseña. No equiparar una lista sin resultados con ausencia de registros.

P0 impide continuar, P1 compromete la tarea, P2 dificulta el uso, P3 afecta al acabado. Sin P0 observado en la lectura. El calendario de siete columnas en menos de 336 dp útiles no puede ofrecer 48 dp de ancho por día P2. Hay selectores repetidos de cuenta con reglas distintas para transferencia, registro y filtros. Compartir medidas y conservar esas reglas. Las pruebas y la matriz por vista se detallan en VALIDATION y EXPERIENCE.
## Cierre

Se corrigieron las dos incidencias clasificadas como P1 en MainActivity. Hay prueba instrumentada del origen de cuenta tras recreación y del acceso sin filtro de cuenta desde Inicio. La limpieza del intervalo de un resumen se verificó por código, sin probar una notificación real de principio a fin. La nueva barra mantiene los nombres a escala normal y la posición del registro. Se verificaron por muestreo el calendario desplazable, el tamaño de los controles y las salidas de Ajustes. El error global tiene desplazamiento, sin inyección de fallo real de la base de datos. Las diferencias visuales y las limitaciones están en [VALIDATION](VALIDATION.md).
