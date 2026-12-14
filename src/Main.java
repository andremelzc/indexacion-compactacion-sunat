import java.util.ArrayList;
import java.util.Scanner;

// Menu de consola del proyecto: Indexacion y Compactacion de Datos a Gran Escala.
// Caso: consulta de los locales anexos de contribuyentes (datos reales de SUNAT).
// Para usarlo como servidor (desde la nube, con pagina web) ver Servidor.java y la carpeta docs.
public class Main {

    static final String TXT = "datos/padron_reducido_local_anexo.txt";
    static final String REPO = "salida/repo";

    public static void main(String[] args) throws Exception {
        Scanner teclado = new Scanner(System.in);
        int opcion = -1;
        while (opcion != 0) {
            System.out.println();
            System.out.println("=== LOCALES ANEXOS SUNAT ===");
            System.out.println("1. Cargar datos desde el TXT (crea F01, F02, ...)");
            System.out.println("2. INDEX(): indexar todos los campos");
            System.out.println("3. Buscar por un campo (con indice)");
            System.out.println("4. Dar de baja por un campo");
            System.out.println("5. PACK(): compactar (elimina las bajas)");
            System.out.println("6. Estado del repositorio (metadata)");
            System.out.println("7. Prueba de rendimiento con 1, 2, 4 y 8 hilos");
            System.out.println("0. Salir");
            opcion = (int) leerNumero(teclado, "Opcion: ");

            if (opcion == 1) {
                long inicio = System.nanoTime();
                Catalogo cat = Repositorio.cargar(TXT, REPO);
                System.out.printf("%d registros en %d archivos, %.0f ms%n", cat.registros(),
                        cat.partes.size(), Repositorio.ms(inicio, System.nanoTime()));
                continue;
            }
            if (opcion == 7) {
                for (String linea : Repositorio.rendimiento(TXT, REPO)) {
                    System.out.println(linea);
                }
                continue;
            }
            if (opcion < 2 || opcion > 6) {
                continue;
            }
            if (!Catalogo.existe(REPO)) {
                System.out.println("Primero carga los datos (opcion 1).");
                continue;
            }
            Catalogo cat = Catalogo.leer(REPO);

            if (opcion == 2) {
                Informe inf = Repositorio.indexar(cat, leerHilos(teclado));
                mostrar(inf.detalle);
                System.out.printf("INDEX(): %d entradas en %.0f ms%n", inf.cantidad, inf.ms);

            } else if (opcion == 3 || opcion == 4) {
                if (!cat.indexado()) {
                    System.out.println("Primero crea los indices (opcion 2).");
                    continue;
                }
                for (int i = 0; i < cat.campos.length; i++) {
                    System.out.println("  " + i + " = " + cat.campos[i]);
                }
                int campo = (int) leerNumero(teclado, "Campo: ");
                if (campo < 0 || campo >= cat.campos.length) {
                    System.out.println("Ese campo no existe.");
                    continue;
                }
                System.out.print("Valor: ");
                String valor = teclado.nextLine();
                System.out.print("Buscar los que EMPIEZAN con ese valor (s/n): ");
                boolean prefijo = teclado.nextLine().trim().equalsIgnoreCase("s");
                if (opcion == 3) {
                    Consulta q = Repositorio.buscar(cat, campo, valor, prefijo, 10);
                    mostrar(q.registros);
                    System.out.printf("Encontrados: %d en %.3f ms (%d bajas ignoradas)%n",
                            q.encontrados, q.ms, q.ignorados);
                } else {
                    System.out.println("Dados de baja: "
                            + Repositorio.baja(cat, campo, valor, prefijo, 4));
                }

            } else if (opcion == 5) {
                long antes = cat.tamano();
                Informe inf = Repositorio.pack(cat, leerHilos(teclado));
                mostrar(inf.detalle);
                System.out.printf("PACK(): %d archivos compactados en %.0f ms (indices: %.0f ms)%n",
                        inf.cantidad, inf.ms, inf.msIndices);
                System.out.println("Tamano: " + antes + " -> " + cat.tamano() + " bytes");

            } else {
                System.out.println("Registros: " + cat.registros() + " (bajas: " + cat.bajas() + ")");
                System.out.println("Tamano: " + cat.tamano() + " bytes");
                System.out.println("Indexado: " + cat.indexado());
                for (Parte p : cat.partes) {
                    System.out.println("  " + p.nombre + ": " + p.registros + " registros, "
                            + p.bajas + " bajas, indexado=" + p.indexado);
                }
            }
        }
        System.out.println("Fin.");
    }

    static void mostrar(ArrayList<String> lineas) {
        for (String linea : lineas) {
            System.out.println("  " + linea);
        }
    }

    static int leerHilos(Scanner teclado) {
        long h = leerNumero(teclado, "Cuantos hilos: ");
        return (int) Math.max(1, Math.min(64, h));
    }

    // Pide un numero por teclado; si escriben otra cosa, vuelve a pedirlo.
    static long leerNumero(Scanner teclado, String mensaje) {
        while (true) {
            System.out.print(mensaje);
            String texto = teclado.nextLine().trim();
            try {
                return Long.parseLong(texto);
            } catch (NumberFormatException e) {
                System.out.println("Escribe un numero.");
            }
        }
    }
}
