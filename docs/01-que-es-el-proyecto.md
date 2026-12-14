# 01 · Qué es el proyecto

[← Volver al README](../README.md)

## El problema

SUNAT publica los **locales anexos** de los contribuyentes: los establecimientos adicionales (sucursales, almacenes, agencias) que declaran además de su domicilio fiscal. Son cientos de miles de filas. Con ese volumen aparecen dos problemas reales:

1. **Buscar es lento.** Para encontrar los locales de un RUC hay que leer el archivo entero, registro por registro.
2. **Borrar deja huecos.** Cuando un local se da de baja, el espacio que ocupaba sigue en el archivo. Con el tiempo el archivo crece con datos muertos.

## La solución

Un repositorio propio en disco, repartido en los archivos F01 … FN y gestionado por su metadata, con dos operaciones:

- **INDEX():** un índice por cada campo de cada archivo, para buscar por búsqueda binaria en tiempo O(log n).
- **PACK():** elimina físicamente los registros dados de baja y rehace los índices afectados.

Las dos se ejecutan **en paralelo**: el trabajo se divide en tareas que los hilos toman de una **cola sincronizada**.

## Caso práctico

Consultar los locales de un contribuyente por su **RUC**, o todos los locales de una zona por su **UBIGEO**; dar de baja los locales de un contribuyente que cierra o de un departamento completo; y recuperar el espacio con PACK. Todo sobre datos reales (ver [02 · El dataset](02-dataset.md)).

## Dónde corre: la nube

El enunciado pide procesamiento a gran escala **en la nube**: el proceso se ejecuta en un servidor, con los datos en una máquina fuerte, y se dispara con una llamada externa. Por eso el proyecto incluye un **servidor HTTP** y una **página web** como cliente. La computadora del usuario solo manda la orden y muestra el resultado; el trabajo pesado ocurre en el servidor. La arquitectura está en [03 · Cómo funciona](03-como-funciona.md) y el estado del despliegue en [04 · Plan y estado](04-plan-y-estado.md).

## Qué se pidió y cómo se cumple

| Pedido | Cómo se cumple | Estado |
|---|---|---|
| Repositorio F1 … FN de acceso directo con longitud variable y metadata | `F01.dat` … `F16.dat` y `catalogo.meta` | Hecho |
| Índice en cada campo, acceso en tiempo logarítmico | 12 índices por archivo, búsqueda binaria | Hecho |
| INDEX() y PACK() en paralelo | Tareas repartidas por la cola | Hecho |
| Cola de sincronización de procesos | `ColaTareas.java` (hilos) | Hecho |
| HPC | Aceleración, eficiencia y tiempo de respuesta medidos | Hecho en local |
| Caso real | Consulta y baja de locales anexos de SUNAT | Hecho |
| Paper e investigación que sustente el proyecto | [09 · Investigación](09-investigacion.md) | Hecho |
| Ejecución en la nube | Servidor HTTP listo; falta la máquina virtual | **Pendiente** |

La tabla junta el documento «Trabajo de aplicación», el temario del curso y los mensajes del profesor. El documento no menciona la nube.

## Lo que el proyecto no es

- No es una base de datos general: tiene un solo tipo de registro y dos índices.
- No usa el padrón completo de ~14 millones de filas, sino el archivo de locales anexos (ver el dataset).
- No es un servicio de producción: la comunicación es HTTP sin cifrar y la seguridad se limita a una clave (ver [03 · Cómo funciona](03-como-funciona.md)).

## Glosario mínimo

- **RUC:** número de 11 dígitos con que SUNAT identifica a cada contribuyente.
- **UBIGEO:** código de seis dígitos de una zona geográfica (departamento, provincia y distrito). Los dos primeros dígitos son el departamento; el 15 es Lima.
- **Índice:** archivo ordenado que dice en qué posición del archivo de datos está cada registro.
- **Baja:** marcar un registro como borrado sin quitarlo todavía del archivo.
- **PACK:** eliminar físicamente las bajas.
- **Hilo:** tarea que corre en paralelo con otras dentro del mismo programa.
