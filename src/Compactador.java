import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

// PACK() de UN archivo: copia los registros activos a un archivo nuevo, sin huecos, y lo pone en
// lugar del viejo. El paralelismo esta en que la cola reparte un archivo distinto a cada hilo.
public class Compactador {

    // Devuelve cuantos registros quedaron.
    public static long compactar(Catalogo cat, int parte) throws Exception {
        File viejo = new File(cat.rutaDatos(parte));
        File nuevo = new File(cat.rutaDatos(parte) + ".nuevo");
        DataInputStream in = new DataInputStream(
                new BufferedInputStream(new FileInputStream(viejo), 1 << 16));
        BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(nuevo), 1 << 16);

        long registros = 0;
        byte[] r = Registro.leerSiguiente(in);
        while (r != null) {
            if (!Registro.borrado(r)) {
                out.write(r);
                registros++;
            }
            r = Registro.leerSiguiente(in);
        }
        out.close();
        in.close();

        // Las posiciones van a cambiar: los indices de este archivo ya no sirven
        for (int c = 0; c < cat.campos.length; c++) {
            new File(cat.rutaIndice(parte, c)).delete();
        }
        Files.move(nuevo.toPath(), viejo.toPath(), StandardCopyOption.REPLACE_EXISTING);
        return registros;
    }
}
