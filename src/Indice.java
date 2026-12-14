import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

// INDEX() de UN campo de UN archivo, y busqueda binaria sobre el indice.
//
// Un indice es un archivo de entradas de tamano fijo: [clave (ancho del campo)][posicion (8 bytes)],
// ordenadas por clave. Como la memoria no alcanza para cualquier tamano, se ordena por bloques
// (ordenamiento externo):
//   1. Se leen los registros y se juntan bloques de TAM_BLOQUE entradas.
//   2. Cada bloque se ordena (merge sort propio) y se guarda en un archivo temporal.
//   3. Se mezclan los temporales en el indice final.
public class Indice {

    public static final int TAM_BLOQUE = 20000;

    // Devuelve cuantas entradas tiene el indice (los registros dados de baja no entran).
    public static long crear(Catalogo cat, int parte, int campo) throws Exception {
        int ancho = cat.anchos[campo];
        String rutaIdx = cat.rutaIndice(parte, campo);

        byte[][] claves = new byte[TAM_BLOQUE][];
        long[] posiciones = new long[TAM_BLOQUE];
        int n = 0;
        int bloques = 0;
        long total = 0;
        long pos = 0;

        DataInputStream in = new DataInputStream(
                new BufferedInputStream(new FileInputStream(cat.rutaDatos(parte)), 1 << 16));
        byte[] r = Registro.leerSiguiente(in);
        while (r != null) {
            if (!Registro.borrado(r)) {
                claves[n] = Registro.clave(Registro.campo(r, campo));
                posiciones[n] = pos;
                n++;
                total++;
                if (n == TAM_BLOQUE) {
                    guardarBloque(claves, posiciones, n, ancho, rutaIdx + "." + bloques);
                    bloques++;
                    n = 0;
                }
            }
            pos = pos + r.length;
            r = Registro.leerSiguiente(in);
        }
        in.close();
        if (n > 0 || bloques == 0) {
            guardarBloque(claves, posiciones, n, ancho, rutaIdx + "." + bloques);
            bloques++;
        }

        mezclar(rutaIdx, bloques, ancho);
        return total;
    }

    static void guardarBloque(byte[][] claves, long[] posiciones, int n, int ancho, String ruta)
            throws IOException {
        mergeSort(claves, posiciones, new byte[n][], new long[n], 0, n);
        DataOutputStream out = new DataOutputStream(
                new BufferedOutputStream(new FileOutputStream(ruta), 1 << 16));
        byte[] relleno = new byte[ancho];       // ceros para completar el ancho
        for (int i = 0; i < n; i++) {
            out.write(claves[i]);
            out.write(relleno, 0, ancho - claves[i].length);
            out.writeLong(posiciones[i]);
        }
        out.close();
    }

    // Mezcla los temporales (ya ordenados): siempre se escribe la menor de las claves "en mano".
    private static void mezclar(String rutaIdx, int bloques, int ancho) throws IOException {
        DataOutputStream salida = new DataOutputStream(
                new BufferedOutputStream(new FileOutputStream(rutaIdx + ".tmp"), 1 << 16));
        DataInputStream[] entradas = new DataInputStream[bloques];
        byte[][] enMano = new byte[bloques][];
        for (int i = 0; i < bloques; i++) {
            entradas[i] = new DataInputStream(new BufferedInputStream(
                    new FileInputStream(rutaIdx + "." + i), 1 << 16));
            enMano[i] = leerEntrada(entradas[i], ancho);
        }

        while (true) {
            int menor = -1;
            for (int i = 0; i < bloques; i++) {
                if (enMano[i] != null && (menor == -1 || comparar(enMano[i], enMano[menor], ancho) < 0)) {
                    menor = i;
                }
            }
            if (menor == -1) {
                break;
            }
            salida.write(enMano[menor]);
            enMano[menor] = leerEntrada(entradas[menor], ancho);
        }

        salida.close();
        for (int i = 0; i < bloques; i++) {
            entradas[i].close();
            new File(rutaIdx + "." + i).delete();
        }
        Files.move(new File(rutaIdx + ".tmp").toPath(), new File(rutaIdx).toPath(),
                StandardCopyOption.REPLACE_EXISTING);
    }

    private static byte[] leerEntrada(DataInputStream in, int ancho) throws IOException {
        int primero = in.read();
        if (primero == -1) {
            return null;
        }
        byte[] e = new byte[ancho + 8];
        e[0] = (byte) primero;
        in.readFully(e, 1, e.length - 1);
        return e;
    }

    // Compara los primeros "largo" bytes (como numeros sin signo).
    static int comparar(byte[] a, byte[] b, int largo) {
        for (int i = 0; i < largo; i++) {
            int x = a[i] & 0xFF;
            int y = b[i] & 0xFF;
            if (x != y) {
                return x - y;
            }
        }
        return 0;
    }

    // Compara dos claves de distinto largo (la mas corta va primero).
    static int compararClaves(byte[] a, byte[] b) {
        int c = comparar(a, b, Math.min(a.length, b.length));
        if (c != 0) {
            return c;
        }
        return a.length - b.length;
    }

    // Busqueda binaria en el archivo de indice, sin cargarlo en memoria.
    // Devuelve las posiciones de los registros cuyo campo es igual a "valor", o que
    // empiezan con "valor" si prefijo es true (por ejemplo, el UBIGEO que empieza con 15).
    public static long[] buscar(Catalogo cat, int parte, int campo, byte[] valor, boolean prefijo)
            throws IOException {
        int ancho = cat.anchos[campo];
        if (valor.length > ancho) {
            return new long[0];
        }
        byte[] buscado = new byte[ancho];
        System.arraycopy(valor, 0, buscado, 0, valor.length);
        int largo = prefijo ? valor.length : ancho;

        RandomAccessFile f = new RandomAccessFile(cat.rutaIndice(parte, campo), "r");
        long n = f.length() / (ancho + 8);
        long primera = limite(f, n, ancho, buscado, largo, false);
        long despues = limite(f, n, ancho, buscado, largo, true);

        // Las entradas que cumplen estan juntas: se leen de una sola vez
        byte[] tramo = new byte[(int) ((despues - primera) * (ancho + 8))];
        f.seek(primera * (ancho + 8));
        f.readFully(tramo);
        f.close();

        long[] posiciones = new long[(int) (despues - primera)];
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(tramo));
        for (int i = 0; i < posiciones.length; i++) {
            in.skipBytes(ancho);
            posiciones[i] = in.readLong();
        }
        return posiciones;
    }

    // Primera entrada cuya clave es >= buscado (o > buscado, si "mayor" es true).
    private static long limite(RandomAccessFile f, long n, int ancho, byte[] buscado, int largo,
                               boolean mayor) throws IOException {
        byte[] clave = new byte[ancho];
        long ini = 0;
        long fin = n;
        while (ini < fin) {
            long medio = (ini + fin) / 2;
            f.seek(medio * (ancho + 8));
            f.readFully(clave);
            int c = comparar(clave, buscado, largo);
            if (c < 0 || (mayor && c == 0)) {
                ini = medio + 1;
            } else {
                fin = medio;
            }
        }
        return ini;
    }

    // Merge sort: ordena claves[ini..fin) y mueve las posiciones junto con sus claves.
    static void mergeSort(byte[][] claves, long[] posiciones, byte[][] auxClaves, long[] auxPos,
                          int ini, int fin) {
        if (fin - ini < 2) {
            return;
        }
        int medio = (ini + fin) / 2;
        mergeSort(claves, posiciones, auxClaves, auxPos, ini, medio);
        mergeSort(claves, posiciones, auxClaves, auxPos, medio, fin);

        int i = ini;
        int j = medio;
        for (int k = ini; k < fin; k++) {
            if (j >= fin || (i < medio && compararClaves(claves[i], claves[j]) <= 0)) {
                auxClaves[k] = claves[i];
                auxPos[k] = posiciones[i];
                i++;
            } else {
                auxClaves[k] = claves[j];
                auxPos[k] = posiciones[j];
                j++;
            }
        }
        for (int k = ini; k < fin; k++) {
            claves[k] = auxClaves[k];
            posiciones[k] = auxPos[k];
        }
    }
}
