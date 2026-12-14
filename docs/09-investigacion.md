# 09 · Investigación que sustenta el proyecto

[← Volver al README](../README.md)

## 1. Problema

Un repositorio de datos a gran escala es una sucesión de archivos F1, F2, …, FN de acceso directo, con registros y campos de longitud variable, gestionados mediante metadata (enunciado del curso). En él aparecen dos costos:

- **Buscar** sin ayuda obliga a leer todo el repositorio, con un tiempo proporcional al número de registros, O(n).
- **Eliminar** marcando registros deja espacio ocupado que solo se recupera reescribiendo los archivos.

El enunciado pide una solución paralela para las dos operaciones: `INDEX()` y `PACK()`.

## 2. Preguntas

1. ¿Cómo indexar todos los campos de un repositorio que puede no caber en memoria?
2. ¿Cómo repartir ese trabajo entre hilos de forma equilibrada?
3. ¿Cuánto se gana con más hilos y qué limita la ganancia?

## 3. Antecedentes

**Computación de alto rendimiento en la nube.** Sharma (2019) revisa la arquitectura, la evaluación de rendimiento, los costos y la escalabilidad del cómputo de alto rendimiento (HPC) en la nube. Propone evaluar con métricas como la aceleración, el volumen de datos procesado por unidad de tiempo y la eficiencia de escalado. Es el artículo de referencia del curso. **No trata indexación, compactación ni colas de sincronización**; de él se toman el contexto y las métricas.

**Ordenar datos que no caben en memoria.** Aggarwal y Vitter (1988) estudian cuántas operaciones de entrada y salida hacen falta para ordenar en disco, y muestran que el ordenamiento por mezcla (*merge sort*) es óptimo en su modelo, salvo un factor constante, para un solo disco. Por eso `INDEX()` ordena bloques que caben en memoria y después los mezcla.

**Índices en disco.** Comer (1979) describe el árbol B y sus variantes como la organización habitual de índices en disco, pensada para insertar y borrar sin reconstruir. En este proyecto el índice se construye entero y se rehace después de compactar, así que se usa un archivo ordenado con entradas de tamaño fijo y búsqueda binaria: también es O(log n) y es más simple. **No es un árbol B.**

**Indexación en procesadores multinúcleo.** Peng, Fatourou y Palpanas (2021) presentan ParIS+, un índice en disco para series de datos que separa la lectura de los datos de la construcción del índice, repartida entre hilos. Es un problema distinto del nuestro, pero muestra la misma idea: en disco, hay que aprovechar los núcleos sin que la entrada y salida los deje ociosos.

**Repartir el trabajo sobre la marcha.** Leis, Boncz, Kemper y Neumann (2014) proponen el paralelismo dirigido por *morsels*: los datos se parten en pedazos pequeños y un despachador los entrega a los hilos conforme quedan libres. En una de sus pruebas, cuando otro proceso ocupó un núcleo, el rendimiento cayó 36.8 % con reparto fijo y 4.7 % con reparto dinámico. Trabajan con consultas sobre bases de datos en memoria, no con índices en disco; el parecido con este proyecto está en la forma de repartir las tareas.

**Paralelismo por particiones.** DeWitt y Gray (1992) describen cómo dividir los datos para que la misma operación trabaje a la vez sobre cada parte, y definen la aceleración (*speedup*) y la escalabilidad (*scaleup*). Señalan tres obstáculos para la ganancia ideal: el costo de arranque, la interferencia por recursos compartidos y las tareas desiguales. Ellos usan varias máquinas que no comparten nada; este proyecto, una sola.

**Sincronización.** Hoare (1974) formaliza el monitor: datos compartidos a los que solo accede un proceso a la vez, con condiciones en las que se puede esperar. En Java, `synchronized`, `wait()` y `notifyAll()` cumplen ese papel. La cola de tareas del proyecto (`ColaTareas.java`) es un monitor con un productor y varios consumidores.

**Límites del paralelismo.** Amdahl (1967) argumenta que la parte secuencial de un programa limita la ganancia por usar más procesadores. Karp y Flatt (1990) proponen estimar esa fracción a partir de la aceleración medida.

## 4. Decisiones de diseño

| Decisión | Razón | Sustento |
|---|---|---|
| Repartir los datos en F01…F16 (50,000 registros) | Cada archivo es una unidad de trabajo independiente y de tamaño parecido | Enunciado (F1…FN); DeWitt y Gray (1992) |
| Metadata en `catalogo.meta` | Campos, anchos de clave, archivos, bajas y estado de los índices se leen de ahí | Enunciado |
| Un índice por campo y por archivo (192 en total) | Permite buscar por cualquier campo | Enunciado |
| Ordenamiento externo en bloques de 20,000 entradas | La memoria usada por hilo no crece con el tamaño del archivo | Aggarwal y Vitter (1988) |
| Entradas de tamaño fijo y búsqueda binaria | Acceso directo a la entrada *k* sin cargar el índice | Comer (1979), por contraste |
| Cola sincronizada de tareas | Cada hilo libre toma la siguiente tarea; no hay reparto fijo | Leis y otros (2014); Hoare (1974) |

**Por qué una cola y no un hilo por índice.** Con un hilo fijo por índice, el número de hilos queda atado al número de índices y un hilo que termina no ayuda a los demás. Con la cola, el número de hilos se elige libremente y las tareas pendientes se reparten solas.

## 5. Método

- **Datos:** 779,251 locales anexos de SUNAT, 12 campos (ver [02](02-dataset.md)).
- **Equipo:** Intel Core i5-8600K (6 núcleos, 6 hilos), 16 GB de RAM, SSD NVMe, Windows 11, Java 21.
- **Procedimiento:** para 1, 2, 4 y 8 hilos se repite 3 veces: cargar, indexar, dar de baja Lima (UBIGEO que empieza con 15) y compactar. Se toma el mejor tiempo.
- **Comprobación:** un programa independiente leyó el TXT original y verificó que los registros, los 192 índices y 15 búsquedas coinciden, antes y después de `PACK()`.

## 6. Resultados (computadora local, no la nube)

| Hilos | INDEX (ms) | Aceleración | Eficiencia | PACK (ms) | Aceleración | Fracción secuencial estimada de INDEX |
|---|---|---|---|---|---|---|
| 1 | 6,308.6 | 1.00 | 100 % | 231.4 | 1.00 | — |
| 2 | 3,369.5 | 1.87 | 94 % | 135.5 | 1.71 | 7 % |
| 4 | 1,925.9 | 3.28 | 82 % | 84.9 | 2.72 | 7 % |
| 8 | 1,539.7 | 4.10 | 51 % | 80.6 | 2.87 | (hay más hilos que núcleos) |

- La fracción secuencial es la métrica de Karp y Flatt: `e = (1/S − 1/p) / (1 − 1/p)`, con aceleración `S` y `p` hilos.
- Con 4 hilos se indexan los 779,251 registros en sus 12 campos en unos 1.9 s (cerca de 4.9 millones de entradas por segundo).
- **Tiempo de respuesta** (una corrida con 4 hilos): el índice del primer campo queda listo a los 206 ms y el del último a los 2,084 ms. Como la cola atiende en orden de llegada, encolar campo por campo permite tener antes los primeros índices.

## 7. Discusión

Entre 2 y 4 hilos la eficiencia se mantiene alta porque las 192 tareas son pequeñas y parecidas. Con 8 hilos en 6 núcleos los hilos se turnan y la eficiencia cae a 51 %. `PACK()` gana menos porque casi todo su trabajo es copiar bytes: con 16 tareas cortas pesan más el disco y el arranque de los hilos.

## 8. Limitaciones

- Las mediciones son de una computadora local. Falta repetirlas en la máquina virtual.
- Una sola máquina y memoria compartida: no es un sistema distribuido.
- Se usa el archivo de locales anexos, no el padrón completo.
- No hay recuperación automática si el equipo se apaga a mitad de `PACK()`.

## Referencias

1. Aggarwal, A. y Vitter, J. S. (1988). The input/output complexity of sorting and related problems. *Communications of the ACM, 31*(9), 1116–1127.
2. Amdahl, G. M. (1967). Validity of the single processor approach to achieving large scale computing capabilities. *AFIPS Spring Joint Computer Conference, 30*, 483–485.
3. Comer, D. (1979). The ubiquitous B-tree. *ACM Computing Surveys, 11*(2), 121–137.
4. DeWitt, D. J. y Gray, J. (1992). Parallel database systems: the future of high performance database systems. *Communications of the ACM, 35*(6), 85–98.
5. Hoare, C. A. R. (1974). Monitors: an operating system structuring concept. *Communications of the ACM, 17*(10), 549–557.
6. Karp, A. H. y Flatt, H. P. (1990). Measuring parallel processor performance. *Communications of the ACM, 33*(5), 539–543.
7. Leis, V., Boncz, P., Kemper, A. y Neumann, T. (2014). Morsel-driven parallelism: a NUMA-aware query evaluation framework for the many-core age. *ACM SIGMOD*, 743–754.
8. Peng, B., Fatourou, P. y Palpanas, T. (2021). ParIS+: Data series indexing on multi-core architectures. *IEEE Transactions on Knowledge and Data Engineering, 33*(5), 2151–2164.
9. Sharma, H. (2019). High performance computing in cloud environment. *International Journal of Computer Engineering and Technology, 10*(5), 183–210. HAL: hal-04686419.
