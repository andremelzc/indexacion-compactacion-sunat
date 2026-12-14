# 03 · Cómo funciona

[← Volver al README](../README.md)

## Vista general

```
 Computadora del usuario                    Máquina del servidor (la nube)
 ┌───────────────────┐   orden HTTP         ┌───────────────────────────────────┐
 │ Navegador (página)│ ───────────────────► │ Servidor Java (puerto 8080)       │
 │        o          │                      │   ├─ entrega la página web        │
 │ curl (consola)    │ ◄─────────────────── │   ├─ recibe las órdenes           │
 └───────────────────┘   estado y resultado │   └─ lanza INDEX / PACK / buscar  │
                                            │ Disco: F01…FN, índices,           │
                                            │        catalogo.meta              │
                                            └───────────────────────────────────┘
```

La computadora del usuario no hace trabajo pesado: manda la orden y muestra la respuesta. El servidor es quien lee y escribe los archivos y usa los hilos.

## Los archivos de datos

Todo vive en `salida/repo/`, que se crea al cargar. El repositorio es la sucesión **F01, F02, … F16**: cada archivo guarda hasta 50,000 registros y tiene sus propios índices.

### `catalogo.meta`: la metadata

Un archivo de texto que **dirige todas las operaciones**: los nombres de los campos (salen del encabezado del TXT), los bytes de la clave de cada campo, la lista de archivos y, de cada uno, cuántos registros y bajas tiene y si está indexado. El programa no tiene los campos escritos en el código: con otro TXT separado por `|` funciona igual.

### `F01.dat` … : los registros

| Parte | Tamaño | Contenido |
|---|---|---|
| Marca de borrado | 1 byte | 0 = activo, 1 = dado de baja |
| Tamaño total | 2 bytes | Cuántos bytes ocupa el registro entero |
| Campos | 1 byte + texto cada uno | Largo del campo y su texto en ISO-8859-1 |

### `F01_c0.idx` … : los índices

Uno **por cada campo de cada archivo** (12 × 16 = 192). Cada entrada mide `ancho del campo + 8` bytes: la clave (completada con ceros) y la posición del registro. Las claves se comparan sin espacios a los lados y en mayúsculas. Como todas las entradas de un índice miden lo mismo, la entrada *k* está en `k × tamaño`, y eso permite la búsqueda binaria sobre el archivo.

## La cola de sincronización (`ColaTareas.java`)

INDEX, PACK y las bajas se dividen en **tareas**. Los hilos no tienen un trabajo asignado: cada uno saca la siguiente tarea de una cola compartida, la hace y vuelve por otra.

- `synchronized`: solo un hilo a la vez toca la lista, así dos no toman la misma tarea.
- `wait()`: si la cola está vacía, el hilo duerme.
- `notifyAll()`: al poner una tarea o cerrar la cola se despierta a los que duermen.

Cada tarea anota cuándo entró, cuándo empezó y cuándo terminó. De ahí salen el **tiempo de espera**, el de **ejecución** y el de **respuesta**.

## INDEX()

Una tarea por cada par (archivo, campo). Cada tarea:

1. Lee su archivo y junta las claves de su campo en bloques de 20,000.
2. Ordena cada bloque con un merge sort propio y lo guarda en un temporal.
3. Mezcla los temporales en el índice final (ordenamiento externo).

Las tareas se encolan campo por campo, así el índice por RUC queda listo antes que el último.

## Buscar con el índice

En cada archivo se hace búsqueda binaria sobre el índice del campo pedido, con `RandomAccessFile` y sin cargarlo en memoria. Las entradas que coinciden están juntas. Con `prefijo=si` se buscan las claves que **empiezan** con el valor: así, `UBIGEO` que empieza con `15` es todo Lima.

## Dar de baja

Una tarea por archivo: busca con el índice y cambia el **primer byte** de cada registro de 0 a 1. Se anota en la metadata. El espacio no se libera hasta PACK.

## PACK()

1. La metadata dice qué archivos tienen bajas. Solo esos se procesan.
2. Una tarea por archivo: copia los registros activos a un archivo nuevo y lo pone en lugar del viejo.
3. Las posiciones cambiaron, así que se rehacen los índices **de esos archivos** con la misma cola.

## El servidor

Está en `Servidor.java` (recibe las órdenes) y `Trabajo.java` (ejecuta los procesos largos en su propio hilo). Usa el servidor HTTP que trae el JDK, sin librerías.

### Órdenes

Todas llevan la clave en la cabecera `X-Clave` (o en `?clave=...`).

| Orden | Qué hace | Respuesta |
|---|---|---|
| `GET /` | La página web (no pide clave) | HTML |
| `GET /estado` | Estado del repositorio | JSON |
| `GET /estado/<id>` | Cómo va un trabajo | JSON |
| `GET /buscar?campo=...&valor=...` | Busca por cualquier campo (atajos `?ruc=` y `?ubigeo=`). `&prefijo=si` busca los que empiezan así; `&comparar=si` mide también el recorrido completo | JSON |
| `POST /cargar` | Reparte el TXT en F01, F02, … | id del trabajo |
| `POST /index?hilos=N` | INDEX() de todos los campos | id del trabajo |
| `POST /pack?hilos=N` | PACK() y reindexado | id del trabajo |
| `POST /baja?campo=...&valor=...` | Da de baja por cualquier campo (atajos `?ruc=` y `?dep=`) | id del trabajo |
| `POST /benchmark` | Mide INDEX y PACK con 1, 2, 4 y 8 hilos | id del trabajo |

Las órdenes largas responden enseguida con un identificador, por ejemplo `{"id":2,"tipo":"index"}`. Luego se consulta `GET /estado/2` hasta que el estado sea `terminado` (o `error`); ahí aparecen el resultado y los tiempos.

### Reglas

- **Un solo trabajo largo a la vez.** Si llega otro, responde 409.
- **No se puede buscar mientras corre un trabajo**, porque los archivos están cambiando (también 409).
- **Clave incorrecta o ausente:** 401. **Falta un paso previo** (por ejemplo, buscar sin índices): 400 con el motivo.

### Límites de seguridad

- La comunicación es **HTTP sin cifrar** y la clave viaja en cada petición. Sirve para una demostración, no para producción.
- Se permite llamar desde cualquier origen (cabecera CORS abierta). En la nube hay que abrir el puerto **solo a las IP del grupo** y cambiar la clave.
- Los identificadores de trabajo viven en memoria: al reiniciar el servidor se pierden.

## El código

| Archivo | Qué hace |
|---|---|
| `Main.java` | Menú de consola |
| `Servidor.java` | Servidor HTTP: rutas, clave y un trabajo a la vez |
| `Trabajo.java` | Un trabajo largo en su propio hilo |
| `Repositorio.java` | Carga, INDEX, PACK, bajas, búsquedas y medición |
| `Catalogo.java` | La metadata |
| `ColaTareas.java` | La cola sincronizada y los hilos que la atienden |
| `Registro.java` | El formato de un registro |
| `Indice.java` | Ordenamiento externo y búsqueda binaria |
| `Compactador.java` | Compactar un archivo |

## Limitaciones conocidas

- Si el equipo se apaga a mitad de PACK, pueden quedar archivos `.nuevo` y la metadata sin actualizar. Se resuelve volviendo a cargar.
- Un solo trabajo largo a la vez.
- Un campo no puede pasar de 255 bytes ni un registro de 65,535.
- Los índices ocupan unos 150 MB, casi el triple que los datos: es el precio de indexar los 12 campos.
