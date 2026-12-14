import java.io.*;
import java.util.ArrayList;
import java.util.Locale;

// El repositorio F1..FN: las operaciones que usan tanto la consola (Main) como el Servidor.
public class Repositorio {

    public static final int REGISTROS_POR_ARCHIVO = 50000;

    // ---------------------------------------------------------------- Carga

    // Lee un TXT con campos separados por | (la primera linea son los nombres) y lo reparte en
    // los archivos F01, F02, ... Los campos y sus anchos quedan anotados en la metadata.
    public static Catalogo cargar(String rutaTxt, String carpeta) throws Exception {
        new File(carpeta).mkdirs();
        vaciar(carpeta);

        BufferedReader lector = new BufferedReader(
                new InputStreamReader(new FileInputStream(rutaTxt), "ISO-8859-1"));
        String encabezado = lector.readLine();
        if (encabezado.endsWith("|")) {
            encabezado = encabezado.substring(0, encabezado.length() - 1);
        }
        String[] nombres = encabezado.split("\\|", -1);

        Catalogo cat = new Catalogo(carpeta);
        cat.campos = new String[nombres.length];
        cat.anchos = new int[nombres.length];
        for (int i = 0; i < nombres.length; i++) {
            cat.campos[i] = Catalogo.normalizar(nombres[i]);
            cat.anchos[i] = 1;
        }

        BufferedOutputStream salida = null;
        Parte parte = null;
        String[] campos = new String[nombres.length];
        String linea = lector.readLine();
        while (linea != null) {
            String[] valores = linea.split("\\|", -1);
            if (valores.length >= nombres.length) {
                if (parte == null || parte.registros == REGISTROS_POR_ARCHIVO) {
                    if (salida != null) {
                        salida.close();
                    }
                    parte = new Parte(String.format("F%02d", cat.partes.size() + 1));
                    cat.partes.add(parte);
                    salida = new BufferedOutputStream(
                            new FileOutputStream(cat.rutaDatos(cat.partes.size() - 1)), 1 << 16);
                }
                for (int i = 0; i < nombres.length; i++) {
                    campos[i] = valores[i];
                    int largo = Registro.clave(valores[i].getBytes("ISO-8859-1")).length;
                    if (largo > cat.anchos[i]) {
                        cat.anchos[i] = largo;
                    }
                }
                salida.write(Registro.aBytes(campos));
                parte.registros++;
            }
            linea = lector.readLine();
        }
        if (salida != null) {
            salida.close();
        }
        lector.close();
        cat.guardar();
        return cat;
    }

    // Borra lo que haya de una carga anterior (solo archivos del repositorio).
    private static void vaciar(String carpeta) {
        File[] archivos = new File(carpeta).listFiles();
        for (int i = 0; archivos != null && i < archivos.length; i++) {
            String n = archivos[i].getName();
            if (n.startsWith("catalogo.") || n.matches("F\\d+[._].*")) {
                archivos[i].delete();
            }
        }
    }

    // ---------------------------------------------------------------- INDEX

    // INDEX(): un indice por cada campo de cada archivo. Cada par (archivo, campo) es una tarea
    // de la cola. Se encolan campo por campo, asi los primeros indices quedan listos antes.
    public static Informe indexar(Catalogo cat, int hilos) throws Exception {
        ArrayList<Integer> todos = new ArrayList<Integer>();
        for (int i = 0; i < cat.partes.size(); i++) {
            todos.add(i);
        }
        return indexar(cat, hilos, todos);
    }

    private static Informe indexar(Catalogo cat, int hilos, ArrayList<Integer> cuales) throws Exception {
        for (int i : cuales) {
            cat.partes.get(i).indexado = false;
        }
        cat.guardar();

        ArrayList<TareaIndice> tareas = new ArrayList<TareaIndice>();
        for (int c = 0; c < cat.campos.length; c++) {
            for (int i : cuales) {
                tareas.add(new TareaIndice(cat, i, c));
            }
        }
        long inicio = System.nanoTime();
        ColaTareas.ejecutar(tareas, hilos);

        Informe inf = new Informe();
        inf.ms = ms(inicio, System.nanoTime());
        for (int i : cuales) {
            cat.partes.get(i).indexado = true;
        }
        cat.guardar();

        // Tiempo de respuesta: en que momento quedo listo el indice de cada campo
        for (int c = 0; c < cat.campos.length; c++) {
            long listo = inicio;
            for (TareaIndice t : tareas) {
                if (t.campo == c) {
                    listo = Math.max(listo, t.fin);
                    inf.cantidad = inf.cantidad + t.entradas;
                }
            }
            inf.detalle.add(String.format(Locale.US, "%s: listo a los %.0f ms",
                    cat.campos[c], ms(inicio, listo)));
        }
        double espera = 0;
        double ejecucion = 0;
        double respuesta = 0;
        for (TareaIndice t : tareas) {
            espera = espera + ms(t.encolada, t.inicio);
            ejecucion = ejecucion + ms(t.inicio, t.fin);
            respuesta = respuesta + ms(t.encolada, t.fin);
        }
        inf.detalle.add(String.format(Locale.US,
                "%d tareas. Promedio por tarea: espera %.0f ms, ejecucion %.0f ms, respuesta %.0f ms",
                tareas.size(), espera / tareas.size(), ejecucion / tareas.size(),
                respuesta / tareas.size()));
        return inf;
    }

    // ---------------------------------------------------------------- PACK

    // PACK(): solo se compactan los archivos que la metadata marca con bajas (una tarea cada uno),
    // y despues se rehacen los indices de esos archivos.
    public static Informe pack(Catalogo cat, int hilos) throws Exception {
        ArrayList<Integer> aIndexar = new ArrayList<Integer>();
        ArrayList<TareaPack> tareas = new ArrayList<TareaPack>();
        for (int i = 0; i < cat.partes.size(); i++) {
            Parte p = cat.partes.get(i);
            if (p.bajas > 0) {
                if (p.indexado) {
                    aIndexar.add(i);
                }
                p.indexado = false;
                tareas.add(new TareaPack(cat, i));
            }
        }
        cat.guardar();

        long inicio = System.nanoTime();
        ColaTareas.ejecutar(tareas, hilos);
        Informe inf = new Informe();
        inf.ms = ms(inicio, System.nanoTime());
        inf.cantidad = tareas.size();

        for (TareaPack t : tareas) {
            Parte p = cat.partes.get(t.parte);
            p.registros = t.registros;
            p.bajas = 0;
            p.bytesBajas = 0;
            inf.detalle.add(String.format(Locale.US, "%s: %d registros, listo a los %.0f ms (hilo %d)",
                    p.nombre, t.registros, ms(inicio, t.fin), t.hilo));
        }
        cat.guardar();

        if (aIndexar.size() > 0) {
            inf.msIndices = indexar(cat, hilos, aIndexar).ms;
        }
        return inf;
    }

    // ---------------------------------------------------------------- Bajas

    // Marca como eliminados los registros cuyo campo coincide (no los borra todavia).
    public static long baja(Catalogo cat, int campo, String valor, boolean prefijo, int hilos)
            throws Exception {
        byte[] buscado = Registro.clave(valor.getBytes("ISO-8859-1"));
        ArrayList<TareaBaja> tareas = new ArrayList<TareaBaja>();
        for (int i = 0; i < cat.partes.size(); i++) {
            tareas.add(new TareaBaja(cat, i, campo, buscado, prefijo));
        }
        ColaTareas.ejecutar(tareas, hilos);

        long total = 0;
        for (TareaBaja t : tareas) {
            cat.partes.get(t.parte).bajas += t.marcados;
            cat.partes.get(t.parte).bytesBajas += t.bytes;
            total = total + t.marcados;
        }
        cat.guardar();
        return total;
    }

    // ---------------------------------------------------------------- Busquedas

    // Busca con los indices en todos los archivos. Devuelve los primeros "maximo" registros.
    public static Consulta buscar(Catalogo cat, int campo, String valor, boolean prefijo, int maximo)
            throws Exception {
        byte[] buscado = Registro.clave(valor.getBytes("ISO-8859-1"));
        Consulta q = new Consulta();

        long inicio = System.nanoTime();
        long[][] posiciones = new long[cat.partes.size()][];
        for (int i = 0; i < cat.partes.size(); i++) {
            posiciones[i] = Indice.buscar(cat, i, campo, buscado, prefijo);
        }
        q.msIndice = ms(inicio, System.nanoTime());

        for (int i = 0; i < cat.partes.size(); i++) {
            boolean hayBajas = cat.partes.get(i).bajas > 0;     // lo dice la metadata
            RandomAccessFile f = new RandomAccessFile(cat.rutaDatos(i), "r");

            // Si hay bajas y son muchas posiciones, sale mas rapido leer el archivo de una vez
            // (cada archivo es pequeno) que saltar miles de veces para mirar la marca de borrado.
            byte[] archivo = null;
            if (hayBajas && posiciones[i].length > 1000) {
                archivo = new byte[(int) f.length()];
                f.readFully(archivo);
            }

            for (int k = 0; k < posiciones[i].length; k++) {
                long pos = posiciones[i][k];
                if (!hayBajas && q.registros.size() >= maximo) {
                    q.encontrados = q.encontrados + posiciones[i].length - k;
                    break;              // sin bajas no hace falta leer los demas
                }
                boolean borrado = false;
                if (archivo != null) {
                    borrado = archivo[(int) pos] == 1;
                } else if (hayBajas) {
                    f.seek(pos);
                    borrado = f.read() == 1;
                }
                if (borrado) {
                    q.ignorados++;
                } else {
                    if (q.registros.size() < maximo) {
                        q.registros.add(Registro.texto(Registro.leerEn(f, pos), cat.campos.length));
                    }
                    q.encontrados++;
                }
            }
            f.close();
        }
        q.ms = ms(inicio, System.nanoTime());
        return q;
    }

    // Lo mismo sin indices: recorre todos los archivos. Sirve para comparar tiempos.
    public static long buscarSecuencial(Catalogo cat, int campo, String valor, boolean prefijo)
            throws Exception {
        byte[] buscado = Registro.clave(valor.getBytes("ISO-8859-1"));
        long encontrados = 0;
        for (int i = 0; i < cat.partes.size(); i++) {
            DataInputStream in = new DataInputStream(
                    new BufferedInputStream(new FileInputStream(cat.rutaDatos(i)), 1 << 16));
            byte[] r = Registro.leerSiguiente(in);
            while (r != null) {
                if (!Registro.borrado(r)) {
                    byte[] clave = Registro.clave(Registro.campo(r, campo));
                    boolean largoSirve = prefijo ? clave.length >= buscado.length
                            : clave.length == buscado.length;
                    if (largoSirve && Indice.comparar(clave, buscado, buscado.length) == 0) {
                        encontrados++;
                    }
                }
                r = Registro.leerSiguiente(in);
            }
            in.close();
        }
        return encontrados;
    }

    // ---------------------------------------------------------------- Rendimiento

    // Mide INDEX() y PACK() con 1, 2, 4 y 8 hilos. Cada medicion se repite 3 veces y se toma la mejor.
    // En cada vuelta se recargan los datos y se dan de baja los locales de Lima (UBIGEO que empieza
    // con 15), para que PACK() tenga trabajo real. Al final deja los datos originales indexados.
    public static ArrayList<String> rendimiento(String rutaTxt, String carpeta) throws Exception {
        int[] cantidades = { 1, 2, 4, 8 };
        ArrayList<String> tabla = new ArrayList<String>();
        tabla.add("Hilos | INDEX (ms) | speedup | eficiencia | PACK (ms) | speedup");
        double baseIndex = 0;
        double basePack = 0;

        for (int hilos : cantidades) {
            double mejorIndex = -1;
            double mejorPack = -1;
            System.out.println("Midiendo con " + hilos + " hilo(s)...");
            for (int vez = 0; vez < 3; vez++) {
                Catalogo cat = cargar(rutaTxt, carpeta);
                double tI = indexar(cat, hilos).ms;
                baja(cat, cat.campo("UBIGEO"), "15", true, hilos);
                double tP = pack(cat, hilos).ms;
                if (mejorIndex < 0 || tI < mejorIndex) {
                    mejorIndex = tI;
                }
                if (mejorPack < 0 || tP < mejorPack) {
                    mejorPack = tP;
                }
            }
            if (hilos == 1) {
                baseIndex = mejorIndex;
                basePack = mejorPack;
            }
            tabla.add(String.format(Locale.US, "%5d | %10.1f | %7.2f | %9.0f%% | %9.1f | %7.2f",
                    hilos, mejorIndex, baseIndex / mejorIndex, 100 * baseIndex / mejorIndex / hilos,
                    mejorPack, basePack / mejorPack));
        }

        indexar(cargar(rutaTxt, carpeta), 4);
        return tabla;
    }

    static double ms(long desde, long hasta) {
        return (hasta - desde) / 1000000.0;
    }
}

// Resultado de INDEX() o PACK().
class Informe {
    double ms;                  // tiempo total
    double msIndices;           // en PACK: tiempo de rehacer los indices
    long cantidad;              // entradas indexadas, o archivos compactados
    ArrayList<String> detalle = new ArrayList<String>();
}

// Resultado de una busqueda.
class Consulta {
    long encontrados;
    long ignorados;             // entradas de registros dados de baja
    double msIndice;            // solo la busqueda binaria
    double ms;                  // busqueda completa (incluye leer los registros)
    ArrayList<String> registros = new ArrayList<String>();
}

class TareaIndice extends Tarea {
    Catalogo cat;
    int parte;
    int campo;
    long entradas;

    TareaIndice(Catalogo cat, int parte, int campo) {
        super("INDEX " + cat.partes.get(parte).nombre + " " + cat.campos[campo]);
        this.cat = cat;
        this.parte = parte;
        this.campo = campo;
    }

    void ejecutar() throws Exception {
        entradas = Indice.crear(cat, parte, campo);
    }
}

class TareaPack extends Tarea {
    Catalogo cat;
    int parte;
    long registros;

    TareaPack(Catalogo cat, int parte) {
        super("PACK " + cat.partes.get(parte).nombre);
        this.cat = cat;
        this.parte = parte;
    }

    void ejecutar() throws Exception {
        registros = Compactador.compactar(cat, parte);
    }
}

class TareaBaja extends Tarea {
    Catalogo cat;
    int parte;
    int campo;
    byte[] valor;
    boolean prefijo;
    long marcados;
    long bytes;

    TareaBaja(Catalogo cat, int parte, int campo, byte[] valor, boolean prefijo) {
        super("BAJA " + cat.partes.get(parte).nombre);
        this.cat = cat;
        this.parte = parte;
        this.campo = campo;
        this.valor = valor;
        this.prefijo = prefijo;
    }

    // Solo cambia el primer byte de cada registro que coincide.
    void ejecutar() throws Exception {
        long[] posiciones = Indice.buscar(cat, parte, campo, valor, prefijo);
        RandomAccessFile f = new RandomAccessFile(cat.rutaDatos(parte), "rw");
        for (int i = 0; i < posiciones.length; i++) {
            f.seek(posiciones[i]);
            if (f.read() == 0) {
                int tamano = f.readUnsignedShort();
                f.seek(posiciones[i]);
                f.write(1);
                marcados++;
                bytes = bytes + tamano;
            }
        }
        f.close();
    }
}
