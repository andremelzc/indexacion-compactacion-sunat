import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;

// La METADATA del repositorio (catalogo.meta). Todo lo que hace el programa lo decide leyendo este
// archivo: que campos hay, cuanto mide la clave de cada uno, que archivos F1..FN existen, cuantos
// registros y bajas tiene cada uno y si ya estan indexados.
public class Catalogo {

    public String carpeta;
    public String[] campos;                 // nombres de los campos (salen del encabezado del TXT)
    public int[] anchos;                    // bytes de la clave de cada campo (el valor mas largo)
    public ArrayList<Parte> partes = new ArrayList<Parte>();   // los archivos F1..FN

    public Catalogo(String carpeta) {
        this.carpeta = carpeta;
    }

    public static boolean existe(String carpeta) {
        return new File(carpeta, "catalogo.meta").exists();
    }

    public String rutaDatos(int parte) {
        return carpeta + "/" + partes.get(parte).nombre + ".dat";
    }

    public String rutaIndice(int parte, int campo) {
        return carpeta + "/" + partes.get(parte).nombre + "_c" + campo + ".idx";
    }

    // Deja un nombre de campo sin tildes y en mayusculas, para poder escribirlo en una orden.
    public static String normalizar(String nombre) {
        String s = Normalizer.normalize(nombre.trim(), Normalizer.Form.NFD);
        s = s.replaceAll("\\p{M}", "");
        return s.toUpperCase().replaceAll("[^A-Z0-9 ]", "").trim();
    }

    // Numero del campo con ese nombre, o -1 si no existe.
    public int campo(String nombre) {
        String buscado = normalizar(nombre);
        for (int i = 0; i < campos.length; i++) {
            if (campos[i].equals(buscado)) {
                return i;
            }
        }
        return -1;
    }

    public boolean indexado() {
        for (Parte p : partes) {
            if (!p.indexado) {
                return false;
            }
        }
        return true;
    }

    public long registros() {
        long n = 0;
        for (Parte p : partes) {
            n = n + p.registros;
        }
        return n;
    }

    public long bajas() {
        long n = 0;
        for (Parte p : partes) {
            n = n + p.bajas;
        }
        return n;
    }

    public long bytesBajas() {
        long n = 0;
        for (Parte p : partes) {
            n = n + p.bytesBajas;
        }
        return n;
    }

    public long tamano() {
        long n = 0;
        for (int i = 0; i < partes.size(); i++) {
            n = n + new File(rutaDatos(i)).length();
        }
        return n;
    }

    // Se escribe primero en un temporal y luego se reemplaza, para no dejar la metadata a medias.
    public void guardar() throws Exception {
        File temporal = new File(carpeta, "catalogo.tmp");
        PrintWriter w = new PrintWriter(temporal, "UTF-8");
        w.println("campos=" + campos.length);
        for (int i = 0; i < campos.length; i++) {
            w.println("campo" + i + ".nombre=" + campos[i]);
            w.println("campo" + i + ".ancho=" + anchos[i]);
        }
        w.println("archivos=" + partes.size());
        for (int i = 0; i < partes.size(); i++) {
            Parte p = partes.get(i);
            w.println("archivo" + i + ".nombre=" + p.nombre);
            w.println("archivo" + i + ".registros=" + p.registros);
            w.println("archivo" + i + ".bajas=" + p.bajas);
            w.println("archivo" + i + ".bytes_bajas=" + p.bytesBajas);
            w.println("archivo" + i + ".indexado=" + p.indexado);
        }
        w.close();
        Files.move(temporal.toPath(), new File(carpeta, "catalogo.meta").toPath(),
                StandardCopyOption.REPLACE_EXISTING);
    }

    public static Catalogo leer(String carpeta) throws Exception {
        HashMap<String, String> m = new HashMap<String, String>();
        BufferedReader r = new BufferedReader(new InputStreamReader(
                new FileInputStream(new File(carpeta, "catalogo.meta")), "UTF-8"));
        String linea = r.readLine();
        while (linea != null) {
            int igual = linea.indexOf('=');
            if (igual > 0) {
                m.put(linea.substring(0, igual), linea.substring(igual + 1));
            }
            linea = r.readLine();
        }
        r.close();

        Catalogo c = new Catalogo(carpeta);
        int n = Integer.parseInt(m.get("campos"));
        c.campos = new String[n];
        c.anchos = new int[n];
        for (int i = 0; i < n; i++) {
            c.campos[i] = m.get("campo" + i + ".nombre");
            c.anchos[i] = Integer.parseInt(m.get("campo" + i + ".ancho"));
        }
        int archivos = Integer.parseInt(m.get("archivos"));
        for (int i = 0; i < archivos; i++) {
            Parte p = new Parte(m.get("archivo" + i + ".nombre"));
            p.registros = Long.parseLong(m.get("archivo" + i + ".registros"));
            p.bajas = Long.parseLong(m.get("archivo" + i + ".bajas"));
            p.bytesBajas = Long.parseLong(m.get("archivo" + i + ".bytes_bajas"));
            p.indexado = Boolean.parseBoolean(m.get("archivo" + i + ".indexado"));
            c.partes.add(p);
        }
        return c;
    }
}

// Lo que la metadata sabe de UN archivo del repositorio.
class Parte {
    String nombre;          // F01, F02, ...
    long registros = 0;     // registros guardados (incluye las bajas)
    long bajas = 0;         // registros marcados para eliminar
    long bytesBajas = 0;    // bytes que ocupan esas bajas
    boolean indexado = false;

    Parte(String nombre) {
        this.nombre = nombre;
    }
}
