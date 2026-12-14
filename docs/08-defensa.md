# 08 · Para la defensa

[← Volver al README](../README.md)

Cada integrante debería poder responder estas preguntas, aunque no haya escrito esa parte. Las respuestas son orientativas: explíquenlas con sus propias palabras. El detalle está en [03 · Cómo funciona](03-como-funciona.md).

## Sobre el proyecto

**¿Qué problema resuelve?**
Buscar locales en un archivo grande sin recorrerlo entero, y recuperar el espacio de los registros dados de baja. Todo sobre datos reales de SUNAT.

**¿Por qué no usar una base de datos?**
El curso pide construirlo de cero y sin librerías, trabajando en disco. Lo que se hace aquí es, en pequeño, lo que una base de datos hace por dentro: archivos de registros, índices y compactación.

**¿Por qué estos datos?**
Son reales y públicos, tienen campos de largo variable y dos claves naturales (RUC y UBIGEO). No es el padrón completo, sino el archivo de locales anexos (779,251 registros).

## Sobre el repositorio y los índices

**¿Qué son F1 … FN?**
Los datos están repartidos en 16 archivos de hasta 50,000 registros. Cada uno tiene sus índices y la metadata (`catalogo.meta`) los describe.

**¿Cuántos índices hay?**
Uno por cada campo de cada archivo: 12 × 16 = 192.

**¿Es un árbol binario o un árbol B?**
No. Es un archivo de entradas de tamaño fijo ordenadas, con búsqueda binaria.

**¿Cómo se ordena algo que no cabe en memoria?**
Con ordenamiento externo: bloques de 20,000 entradas, cada uno a un temporal, y después una mezcla.

## Sobre la cola, PACK y los hilos

**¿Cómo funciona la cola de sincronización?**
El hilo principal pone tareas y los trabajadores las sacan. `synchronized` evita que dos tomen la misma, `wait()` duerme al que no tiene trabajo y `notifyAll()` lo despierta.

**¿Por qué no un hilo por índice?**
Habría que crear tantos hilos como índices (192) o repartirlos de antemano. Con la cola se elige la cantidad de hilos y el que se desocupa toma lo que falta.

**¿Qué es el tiempo de respuesta?**
El que pasa desde que una tarea entra a la cola hasta que termina: espera más ejecución.

**¿Cómo trabaja PACK en paralelo?**
Cada archivo con bajas es una tarea: un hilo lo copia sin los registros marcados. Los archivos son independientes, así que no hay que coordinar posiciones.

**¿Por qué hay que rehacer índices después de PACK?**
Porque los registros cambian de posición. Solo se rehacen los de los archivos compactados.

**¿Por qué dar de baja no libera espacio?**
Solo cambia el primer byte del registro. El espacio se recupera con PACK.

**¿Por qué la mejora con más hilos es limitada?**
Queda una parte secuencial (cerca del 7 % en INDEX), el disco es compartido y con más hilos que núcleos solo se turnan. Ver [09](09-investigacion.md).

## Sobre la nube y el servidor

**¿Qué corre en la nube y qué en la computadora del usuario?**
En la nube están el programa y los datos; ahí se ejecutan INDEX y PACK. En la computadora del usuario solo hay un navegador o una consola que manda la orden y muestra el resultado.

**¿Dónde está la «llamada externa» que pide el enunciado?**
En la orden HTTP al servidor, que se puede mandar desde la página o desde la consola con `curl`. Lanza el proceso en el servidor.

**¿Por qué el servidor hace un solo trabajo a la vez?**
Porque mientras corre uno, los archivos están cambiando. Si otro trabajo o una búsqueda leyeran al mismo tiempo, verían datos a medias.

**¿Por qué HTTP y no otra cosa?**
Porque el JDK trae un servidor HTTP, así que no hace falta ninguna librería, y cualquier cliente (navegador, `curl`) puede usarlo.

**¿Qué tan seguro es?**
Poco: la clave viaja sin cifrar. Sirve para la demostración. La protección real es abrir el puerto solo a las IP del grupo y cambiar la clave.

## Sobre las limitaciones (conviene decirlas antes de que las pregunten)

- Se usa el archivo de locales anexos, no el padrón completo.
- Si el equipo se apaga a mitad de PACK, hay que volver a cargar los datos.
- Los números de la nube son los que se midieron en la máquina elegida; las pruebas locales son preliminares.
- Un campo no puede pasar de 255 bytes ni un registro de 65,535.

## Preguntas que nos conviene hacerle al profesor

- ¿Basta una máquina virtual en la nube con el programa y los datos, o espera otro tipo de servicio?
- ¿Es obligatorio un disparador en particular (servicio de Windows, procedimiento almacenado) o basta una llamada HTTP?
- ¿Es suficiente el archivo de locales anexos o necesita el padrón completo?
