import java.util.ArrayList;
import java.util.Locale;

// Un trabajo largo que corre en segundo plano dentro del servidor (cargar, INDEX, PACK, bajas, prueba).
// El cliente recibe el numero (id) del trabajo y despues pregunta como va con GET /estado/<id>.
public class Trabajo extends Thread {

    public int id;
    public String tipo;        // cargar, index, pack, baja, benchmark
    public int hilos;
    public int campo;          // solo para las bajas
    public String valor;
    public boolean prefijo;
    public volatile String estado = "en curso";   // en curso, terminado o error
    public String resultado = "";
    public ArrayList<String> detalle = new ArrayList<String>();   // lineas extra (tiempos por indice)
    public long inicio;
    public volatile long fin = 0;

    public Trabajo(int id, String tipo, int hilos) {
        this.id = id;
        this.tipo = tipo;
        this.hilos = hilos;
    }

    // Milisegundos que lleva (o que tardo, si ya termino).
    public double ms() {
        long hasta = System.nanoTime();
        if (fin != 0) {
            hasta = fin;
        }
        return (hasta - inicio) / 1000000.0;
    }

    public void run() {
        inicio = System.nanoTime();
        String estadoFinal = "terminado";
        try {
            if (tipo.equals("cargar")) {
                Catalogo cat = Repositorio.cargar(Main.TXT, Main.REPO);
                resultado = cat.registros() + " registros cargados en " + cat.partes.size()
                        + " archivos, " + cat.tamano() + " bytes. Falta crear los índices.";

            } else if (tipo.equals("index")) {
                Informe inf = Repositorio.indexar(Catalogo.leer(Main.REPO), hilos);
                detalle = inf.detalle;
                resultado = String.format(Locale.US, "INDEX con %d hilo(s): %d entradas en %.0f ms.",
                        hilos, inf.cantidad, inf.ms);

            } else if (tipo.equals("pack")) {
                Catalogo cat = Catalogo.leer(Main.REPO);
                long antes = cat.tamano();
                Informe inf = Repositorio.pack(cat, hilos);
                detalle = inf.detalle;
                resultado = String.format(Locale.US,
                        "PACK con %d hilo(s): %d archivos compactados en %.0f ms. El repositorio pasó de "
                        + "%d a %d bytes. Índices reconstruidos en %.0f ms.",
                        hilos, inf.cantidad, inf.ms, antes, cat.tamano(), inf.msIndices);

            } else if (tipo.equals("baja")) {
                Catalogo cat = Catalogo.leer(Main.REPO);
                long marcados = Repositorio.baja(cat, campo, valor, prefijo, hilos);
                resultado = "Locales dados de baja con " + cat.campos[campo]
                        + (prefijo ? " que empieza con " : " igual a ") + valor + ": " + marcados;

            } else if (tipo.equals("benchmark")) {
                detalle = Repositorio.rendimiento(Main.TXT, Main.REPO);
                resultado = "Medición con 1, 2, 4 y 8 hilos (speedup = tiempo con 1 hilo / tiempo con N).";
            }
        } catch (Throwable e) {
            estadoFinal = "error";
            resultado = e.toString();
        }
        fin = System.nanoTime();
        estado = estadoFinal;
        Servidor.terminar(this);
    }
}
