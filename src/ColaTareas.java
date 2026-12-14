import java.util.LinkedList;
import java.util.List;

// MODULO DE SINCRONIZACION: cola de tareas compartida por varios hilos (productor / consumidor).
// El hilo principal PONE tareas; los hilos trabajadores las SACAN de una en una.
//   - synchronized: solo un hilo a la vez toca la lista, asi dos no toman la misma tarea.
//   - wait():       si no hay tareas, el trabajador duerme sin gastar procesador.
//   - notifyAll():  al poner una tarea (o cerrar la cola) se despierta a los que duermen.
// La usan INDEX(), PACK() y las bajas. No usa java.util.concurrent: esta hecha a mano.
public class ColaTareas {

    private LinkedList<Tarea> pendientes = new LinkedList<Tarea>();
    private boolean cerrada = false;
    private Exception error = null;

    public synchronized void poner(Tarea t) {
        t.encolada = System.nanoTime();
        pendientes.addLast(t);
        notifyAll();
    }

    // Ya no llegaran mas tareas: los trabajadores terminan cuando la cola se vacie.
    public synchronized void cerrar() {
        cerrada = true;
        notifyAll();
    }

    // Devuelve la siguiente tarea, o null cuando no queda nada por hacer.
    public synchronized Tarea sacar() throws InterruptedException {
        while (pendientes.isEmpty() && !cerrada) {
            wait();
        }
        if (pendientes.isEmpty()) {
            return null;
        }
        return pendientes.removeFirst();
    }

    // Si una tarea falla se guarda el error y se descartan las pendientes.
    synchronized void fallar(Tarea t, Throwable e) {
        if (error == null) {
            error = new Exception("fallo la tarea " + t.nombre + ": " + e, e);
        }
        pendientes.clear();
    }

    // Ejecuta todas las tareas con numHilos trabajadores y espera a que terminen.
    public static void ejecutar(List<? extends Tarea> tareas, int numHilos) throws Exception {
        ColaTareas cola = new ColaTareas();
        Trabajador[] hilos = new Trabajador[numHilos];
        for (int i = 0; i < numHilos; i++) {
            hilos[i] = new Trabajador(cola, i + 1);
            hilos[i].start();
        }
        for (Tarea t : tareas) {
            cola.poner(t);
        }
        cola.cerrar();
        for (int i = 0; i < numHilos; i++) {
            hilos[i].join();
        }
        if (cola.error != null) {
            throw cola.error;
        }
    }
}

// Hilo que repite: saco una tarea, la hago, vuelvo por otra.
class Trabajador extends Thread {

    private ColaTareas cola;
    private int numero;

    Trabajador(ColaTareas cola, int numero) {
        this.cola = cola;
        this.numero = numero;
    }

    public void run() {
        try {
            Tarea t = cola.sacar();
            while (t != null) {
                t.hilo = numero;
                t.inicio = System.nanoTime();
                try {
                    t.ejecutar();
                } catch (Throwable e) {      // incluye quedarse sin memoria
                    cola.fallar(t, e);
                }
                t.fin = System.nanoTime();
                t = cola.sacar();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

// Una unidad de trabajo. Guarda sus tiempos para medir el tiempo de respuesta.
abstract class Tarea {
    String nombre;
    int hilo;       // que trabajador la hizo
    long encolada;  // cuando entro a la cola (nanosegundos)
    long inicio;    // cuando un hilo la tomo
    long fin;       // cuando termino

    Tarea(String nombre) {
        this.nombre = nombre;
    }

    abstract void ejecutar() throws Exception;
}
