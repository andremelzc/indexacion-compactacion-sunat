# 07 · Mediciones

[← Volver al README](../README.md)

Aquí van los tiempos del proyecto. Hay dos cosas distintas:

- **Pruebas preliminares:** hechas en computadoras locales. Sirven para comprobar que todo funciona y para ver el comportamiento, pero **no son los resultados de la nube**.
- **Resultados en la nube:** se llenan cuando el servidor esté desplegado. **Son los que se presentan.**

La prueba de rendimiento (botón «Medir con 1, 2, 4 y 8 hilos» o `POST /benchmark`) hace, para cada cantidad de hilos y tres veces, lo siguiente: carga los datos, crea los dos índices, da de baja todos los locales de Lima (departamento 15) y compacta. Se toma el **mejor** de los tres tiempos. «Aceleración» es el tiempo con 1 hilo dividido entre el tiempo con N hilos.

## Resultados en la nube (llenar)

**Máquina:** ____________ · **Núcleos:** ____ · **RAM:** ____ · **Disco:** ____ · **Fecha:** ____

| Hilos | INDEX (ms) | Aceleración | PACK (ms) | Aceleración |
|---|---|---|---|---|
| 1 | | | | |
| 2 | | | | |
| 4 | | | | |
| 8 | | | | |

| Búsqueda | Con índice (ms) | Recorrido completo (ms) | Mejora |
|---|---|---|---|
| RUC 20100070970 | | | |
| UBIGEO 250101 | | | |

Anotar también cuántas veces se corrió la medición y si los resultados fueron parecidos.

## Pruebas preliminares

### Computadora de un integrante

i5-8600K (6 núcleos), 16 GB, SSD NVMe, Windows 11, Java 21. Mejor de 3 corridas. INDEX = 12 campos × 16 archivos.

| Hilos | INDEX (ms) | Aceleración | Eficiencia | PACK (ms) | Aceleración |
|---|---|---|---|---|---|
| 1 | 6,308.6 | 1.00 | 100 % | 231.4 | 1.00 |
| 2 | 3,369.5 | 1.87 | 94 % | 135.5 | 1.71 |
| 4 | 1,925.9 | 3.28 | 82 % | 84.9 | 2.72 |
| 8 | 1,539.7 | 4.10 | 51 % | 80.6 | 2.87 |

Tiempo de respuesta con 4 hilos (una corrida): primer índice listo a los 206 ms, el último a los 2,084 ms.

| Búsqueda | Locales | Con índice (ms) | Recorrido completo (ms) |
|---|---|---|---|
| RUC 20100070970 | 1,021 | 10 a 11 | 95 a 116 |
| UBIGEO 250101 | 6,789 | 11 a 12 | 93 a 96 |
| NOMBRE DE VIA = BRASIL | 1,137 | 11 | 103 |

La búsqueda con índice consulta 16 índices (uno por archivo), por eso un valor con pocos locales tarda casi lo mismo que uno con mil.

Efecto de PACK al dar de baja Lima: 313,833 locales, de 52,054,541 a 30,676,274 bytes.

## Cómo presentar las cifras

- Usar **solo** las de la tabla de la nube en la presentación como resultado.
- Citar las preliminares como «pruebas locales», con la máquina indicada.
- No inventar ni redondear a favor. Si la mejora con hilos es modesta, explicarla con la parte del proceso que no se paraleliza (ver [03](03-como-funciona.md)).
