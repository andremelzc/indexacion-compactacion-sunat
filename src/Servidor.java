import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Locale;

// Servidor del proyecto: recibe ordenes por HTTP y ejecuta el proceso pesado en la maquina donde corre
// (la maquina de la nube). Solo usa el JDK (com.sun.net.httpserver), sin librerias externas.
//
// Uso:  java -cp out Servidor [puerto] [clave]       (puerto 8080 y clave "demo" por defecto)
// Se arranca desde la carpeta "proyecto": ahi estan las carpetas salida/, datos/ y web/.
//
// Ordenes (todas llevan la clave en la cabecera X-Clave, o en ?clave=...):
//   GET  /                      la pagina web (no pide clave)
//   GET  /estado                estado general del repositorio
//   GET  /estado/<id>           como va un trabajo
//   GET  /buscar?campo=NOMBRE+DE+VIA&valor=BRASIL   busqueda con indice por cualquier campo
//        (atajos: ?ruc=... y ?ubigeo=...; &prefijo=si busca los que empiezan asi;
//         &comparar=si tambien mide el recorrido secuencial)
//   POST /cargar                carga el TXT de SUNAT repartido en F01, F02, ...
//   POST /index?hilos=N         INDEX() de todos los campos, con la cola de tareas
//   POST /pack?hilos=N          PACK() y reindexado, con la cola de tareas
//   POST /baja?campo=...&valor=...   da de baja (atajos: ?ruc=... o ?dep=15 para un departamento)
//   POST /benchmark             prueba con 1, 2, 4 y 8 hilos
public class Servidor implements HttpHandler {

    static String clave = "demo";
    static HashMap<Integer, Trabajo> trabajos = new HashMap<Integer, Trabajo>();
    static Trabajo actual = null;   // el trabajo que esta corriendo (null = libre)
    static int contador = 0;

    public static void main(String[] args) throws Exception {
        int puerto = 8080;
        if (System.getenv("PORT") != null) {
            puerto = Integer.parseInt(System.getenv("PORT"));
        }
        if (args.length > 0) {
            puerto = Integer.parseInt(args[0]);
        }
        if (args.length > 1) {
            clave = args[1];
        }

        HttpServer servidor = HttpServer.create(new InetSocketAddress(puerto), 0);
        servidor.createContext("/", new Servidor());
        servidor.start();
        System.out.println("Servidor escuchando en el puerto " + puerto + " (clave: " + clave + ")");
    }

    // Solo un trabajo largo a la vez: mientras uno corre, los archivos estan cambiando.
    static synchronized boolean iniciar(Trabajo t) {
        if (actual != null) {
            return false;
        }
        contador++;
        t.id = contador;
        trabajos.put(t.id, t);
        actual = t;
        t.start();
        return true;
    }

    static synchronized void terminar(Trabajo t) {
        if (actual == t) {
            actual = null;
        }
    }

    // Se llama por cada peticion que llega.
    public void handle(HttpExchange ex) throws IOException {
        try {
            String metodo = ex.getRequestMethod();
            String ruta = ex.getRequestURI().getPath();
            String consulta = ex.getRequestURI().getQuery();
            System.out.println(metodo + " " + ruta + (consulta == null ? "" : "?" + consulta));

            if (metodo.equals("OPTIONS")) {
                Headers h = ex.getResponseHeaders();
                h.set("Access-Control-Allow-Origin", "*");
                h.set("Access-Control-Allow-Headers", "X-Clave");
                h.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
                ex.sendResponseHeaders(204, -1);
                ex.close();
                return;
            }

            if (ruta.equals("/favicon.ico")) {      // los navegadores lo piden solos; no hay icono
                ex.sendResponseHeaders(204, -1);
                ex.close();
                return;
            }

            if (ruta.equals("/") || ruta.equals("/index.html")) {
                File pagina = new File("web/index.html");
                if (!pagina.exists()) {
                    responder(ex, 404, "text/plain", "No se encuentra web/index.html");
                } else {
                    responder(ex, 200, "text/html", leerArchivo(pagina));
                }
                return;
            }

            // Todo lo demas necesita la clave
            String recibida = ex.getRequestHeaders().getFirst("X-Clave");
            if (recibida == null) {
                recibida = param(consulta, "clave");
            }
            if (recibida == null || !recibida.equals(clave)) {
                responder(ex, 401, "application/json", error("clave incorrecta"));
                return;
            }

            if (ruta.equals("/estado") && metodo.equals("GET")) {
                responder(ex, 200, "application/json", estadoGeneral());

            } else if (ruta.startsWith("/estado/") && metodo.equals("GET")) {
                int id = Integer.parseInt(ruta.substring(8));
                Trabajo t = trabajos.get(id);
                if (t == null) {
                    responder(ex, 404, "application/json", error("no existe ese trabajo"));
                } else {
                    responder(ex, 200, "application/json", describir(t));
                }

            } else if (ruta.equals("/buscar") && metodo.equals("GET")) {
                buscar(ex, consulta);

            } else if (metodo.equals("POST") && (ruta.equals("/cargar") || ruta.equals("/index")
                    || ruta.equals("/pack") || ruta.equals("/baja") || ruta.equals("/benchmark"))) {
                lanzar(ex, ruta, consulta);

            } else {
                responder(ex, 404, "application/json", error("orden desconocida: " + metodo + " " + ruta));
            }
        } catch (NumberFormatException e) {
            responder(ex, 400, "application/json", error("un parametro debe ser un numero"));
        } catch (Exception e) {
            responder(ex, 500, "application/json", error(e.toString()));
        }
    }

    // Arranca un trabajo largo (cargar, index, pack, baja, benchmark) despues de revisar que se pueda.
    static void lanzar(HttpExchange ex, String ruta, String consulta) throws Exception {
        String tipo = ruta.substring(1);
        int hilos = 4;
        if (param(consulta, "hilos") != null) {
            hilos = Integer.parseInt(param(consulta, "hilos"));
        }
        if (hilos < 1 || hilos > 64) {
            responder(ex, 400, "application/json", error("hilos debe estar entre 1 y 64"));
            return;
        }
        if (actual != null) {
            responder(ex, 409, "application/json", error("hay un trabajo en curso, espera a que termine"));
            return;
        }

        Trabajo t = new Trabajo(0, tipo, hilos);
        if (tipo.equals("cargar") || tipo.equals("benchmark")) {
            if (!new File(Main.TXT).exists()) {
                responder(ex, 400, "application/json", error("no se encuentra " + Main.TXT));
                return;
            }
        } else if (!Catalogo.existe(Main.REPO)) {
            responder(ex, 400, "application/json", error("primero hay que cargar los datos (POST /cargar)"));
            return;
        }

        if (tipo.equals("baja")) {
            Catalogo cat = Catalogo.leer(Main.REPO);
            if (param(consulta, "ruc") != null) {
                t.campo = cat.campo("RUC");
                t.valor = param(consulta, "ruc");
            } else if (param(consulta, "dep") != null) {
                t.campo = cat.campo("UBIGEO");        // el UBIGEO empieza con el departamento
                t.valor = param(consulta, "dep");
                t.prefijo = true;
            } else if (param(consulta, "campo") != null && param(consulta, "valor") != null) {
                t.campo = cat.campo(param(consulta, "campo"));
                t.valor = param(consulta, "valor");
                t.prefijo = "si".equals(param(consulta, "prefijo"));
            } else {
                responder(ex, 400, "application/json", error("falta ruc=..., dep=... o campo=...&valor=..."));
                return;
            }
            if (t.campo < 0) {
                responder(ex, 400, "application/json", error("ese campo no existe"));
                return;
            }
            if (t.valor.trim().length() == 0) {
                responder(ex, 400, "application/json", error("el valor no puede estar vacio"));
                return;
            }
            if (!cat.indexado()) {
                responder(ex, 400, "application/json", error("primero hay que crear los indices (POST /index)"));
                return;
            }
        }

        if (!iniciar(t)) {
            responder(ex, 409, "application/json", error("hay un trabajo en curso, espera a que termine"));
        } else {
            responder(ex, 202, "application/json", "{\"id\":" + t.id + ",\"tipo\":\"" + t.tipo + "\"}");
        }
    }

    // Busqueda con los indices. Si hay un trabajo corriendo, se rechaza: los archivos estan cambiando.
    static void buscar(HttpExchange ex, String consulta) throws Exception {
        if (actual != null) {
            responder(ex, 409, "application/json", error("hay un trabajo en curso, espera a que termine"));
            return;
        }
        if (!Catalogo.existe(Main.REPO) || !Catalogo.leer(Main.REPO).indexado()) {
            responder(ex, 400, "application/json", error("primero hay que cargar los datos y crear los indices"));
            return;
        }
        Catalogo cat = Catalogo.leer(Main.REPO);
        String nombre = param(consulta, "campo");
        String valor = param(consulta, "valor");
        if (param(consulta, "ruc") != null) {
            nombre = "RUC";
            valor = param(consulta, "ruc");
        } else if (param(consulta, "ubigeo") != null) {
            nombre = "UBIGEO";
            valor = param(consulta, "ubigeo");
        }
        if (nombre == null || valor == null || valor.trim().length() == 0) {
            responder(ex, 400, "application/json", error("falta campo=...&valor=... (o ruc=..., ubigeo=...)"));
            return;
        }
        int campo = cat.campo(nombre);
        if (campo < 0) {
            responder(ex, 400, "application/json", error("ese campo no existe"));
            return;
        }
        boolean prefijo = "si".equals(param(consulta, "prefijo"));

        Consulta q = Repositorio.buscar(cat, campo, valor, prefijo, 10);
        StringBuilder lista = new StringBuilder();
        for (String r : q.registros) {
            if (lista.length() > 0) {
                lista.append(',');
            }
            lista.append('"').append(escapar(r)).append('"');
        }
        String json = "{\"encontrados\":" + q.encontrados + ",\"bajas_ignoradas\":" + q.ignorados
                + ",\"ms\":" + num(q.ms) + ",\"registros\":[" + lista + "]";
        if ("si".equals(param(consulta, "comparar"))) {
            long inicio = System.nanoTime();
            long n = Repositorio.buscarSecuencial(cat, campo, valor, prefijo);
            json = json + ",\"ms_secuencial\":" + num((System.nanoTime() - inicio) / 1000000.0)
                    + ",\"encontrados_secuencial\":" + n;
        }
        responder(ex, 200, "application/json", json + "}");
    }

    // El estado sale de la metadata: no hace falta recorrer los datos.
    static String estadoGeneral() throws Exception {
        boolean hayDatos = Catalogo.existe(Main.REPO);
        Trabajo enCurso = actual;
        if (enCurso != null) {
            return "{\"ocupado\":true,\"trabajo\":" + enCurso.id + ",\"tipo\":\"" + enCurso.tipo + "\"}";
        }
        if (!hayDatos) {
            return "{\"datos\":false,\"indices\":false,\"ocupado\":false}";
        }
        Catalogo cat = Catalogo.leer(Main.REPO);
        String campos = "";
        for (int i = 0; i < cat.campos.length; i++) {
            campos = campos + (i > 0 ? "," : "") + "\"" + escapar(cat.campos[i]) + "\"";
        }
        // Lo que la metadata dice de cada archivo, para dibujarlos en la pagina
        String partes = "";
        for (Parte p : cat.partes) {
            partes = partes + (partes.length() > 0 ? "," : "") + "{\"nombre\":\"" + p.nombre
                    + "\",\"registros\":" + p.registros + ",\"bajas\":" + p.bajas + "}";
        }
        return "{\"datos\":true,\"indices\":" + cat.indexado() + ",\"ocupado\":false"
                + ",\"archivos\":" + cat.partes.size()
                + ",\"activos\":" + (cat.registros() - cat.bajas()) + ",\"bajas\":" + cat.bajas()
                + ",\"tamano\":" + cat.tamano() + ",\"bytes_bajas\":" + cat.bytesBajas()
                + ",\"campos\":[" + campos + "]"
                + ",\"capacidad\":" + Repositorio.REGISTROS_POR_ARCHIVO + ",\"partes\":[" + partes + "]}";
    }

    static String describir(Trabajo t) {
        return "{\"id\":" + t.id + ",\"tipo\":\"" + t.tipo + "\",\"estado\":\"" + t.estado + "\",\"hilos\":"
                + t.hilos + ",\"ms\":" + num(t.ms()) + ",\"resultado\":\"" + escapar(t.resultado)
                + "\",\"detalle\":[" + lineas(t) + "]}";
    }

    // Las lineas de detalle de un trabajo, solo cuando ya termino.
    static String lineas(Trabajo t) {
        String r = "";
        if (!t.estado.equals("en curso")) {
            for (String linea : t.detalle) {
                r = r + (r.length() > 0 ? "," : "") + "\"" + escapar(linea) + "\"";
            }
        }
        return r;
    }

    static String error(String mensaje) {
        return "{\"error\":\"" + escapar(mensaje) + "\"}";
    }

    // Valor de un parametro de la direccion (?nombre=valor&otro=...). Devuelve null si no esta.
    static String param(String consulta, String nombre) {
        if (consulta == null) {
            return null;
        }
        String[] partes = consulta.split("&");
        for (int i = 0; i < partes.length; i++) {
            int igual = partes[i].indexOf('=');
            if (igual > 0 && partes[i].substring(0, igual).equals(nombre)) {
                try {
                    return URLDecoder.decode(partes[i].substring(igual + 1), "UTF-8");
                } catch (Exception e) {
                    return null;
                }
            }
        }
        return null;
    }

    // Prepara un texto para ponerlo dentro de un JSON.
    static String escapar(String s) {
        String r = "";
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') {
                r = r + "\\\"";
            } else if (c == '\\') {
                r = r + "\\\\";
            } else if (c == '\n') {
                r = r + "\\n";
            } else if (c < 32) {
                r = r + " ";
            } else {
                r = r + c;
            }
        }
        return r;
    }

    static String num(double x) {
        return String.format(Locale.US, "%.3f", x);
    }

    static String leerArchivo(File f) throws IOException {
        byte[] b = new byte[(int) f.length()];
        FileInputStream in = new FileInputStream(f);
        int leidos = 0;
        while (leidos < b.length) {
            int n = in.read(b, leidos, b.length - leidos);
            if (n < 0) {
                break;
            }
            leidos = leidos + n;
        }
        in.close();
        return new String(b, "UTF-8");
    }

    // Acomoda un JSON en varias lineas con sangria para que se lea bien en la terminal.
    static String ordenar(String json) {
        StringBuilder r = new StringBuilder();
        int nivel = 0;
        boolean enTexto = false;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (enTexto) {
                r.append(c);
                if (c == '\\' && i + 1 < json.length()) {
                    i++;
                    r.append(json.charAt(i));
                } else if (c == '"') {
                    enTexto = false;
                }
            } else if (c == '"') {
                enTexto = true;
                r.append(c);
            } else if (c == '{' || c == '[') {
                char cierre = (c == '{') ? '}' : ']';
                if (i + 1 < json.length() && json.charAt(i + 1) == cierre) {
                    r.append(c).append(cierre);
                    i++;
                } else {
                    nivel++;
                    r.append(c).append('\n').append(sangria(nivel));
                }
            } else if (c == '}' || c == ']') {
                nivel--;
                r.append('\n').append(sangria(nivel)).append(c);
            } else if (c == ',') {
                r.append(",\n").append(sangria(nivel));
            } else if (c == ':') {
                r.append(": ");
            } else {
                r.append(c);
            }
        }
        return r.append('\n').toString();
    }

    static String sangria(int nivel) {
        String s = "";
        for (int i = 0; i < nivel; i++) {
            s = s + "  ";
        }
        return s;
    }

    static void responder(HttpExchange ex, int codigo, String tipo, String texto) throws IOException {
        if (tipo.equals("application/json")) {
            texto = ordenar(texto);
        }
        byte[] b = texto.getBytes("UTF-8");
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", tipo + "; charset=utf-8");
        h.set("Access-Control-Allow-Origin", "*");
        ex.sendResponseHeaders(codigo, b.length);
        OutputStream o = ex.getResponseBody();
        o.write(b);
        o.close();
    }
}
