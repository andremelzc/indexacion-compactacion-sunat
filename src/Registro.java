import java.io.*;

// Formato de un registro de longitud variable en disco:
//   [1 byte borrado][2 bytes tamano total][largo campo 1][campo 1][largo campo 2][campo 2]...
// El numero de campos no esta fijo en el codigo: lo dice la metadata (Catalogo).
public class Registro {

    // Arma los bytes de un registro activo.
    public static byte[] aBytes(String[] campos) throws Exception {
        byte[][] datos = new byte[campos.length][];
        int total = 3;
        for (int i = 0; i < campos.length; i++) {
            datos[i] = campos[i].getBytes("ISO-8859-1");
            if (datos[i].length > 255) {
                throw new IOException("un campo pasa de 255 bytes: " + campos[i]);
            }
            total = total + 1 + datos[i].length;
        }
        if (total > 65535) {
            throw new IOException("un registro pasa de 65535 bytes");
        }

        byte[] b = new byte[total];
        b[1] = (byte) (total >> 8);
        b[2] = (byte) total;
        int pos = 3;
        for (int i = 0; i < campos.length; i++) {
            b[pos] = (byte) datos[i].length;
            pos++;
            System.arraycopy(datos[i], 0, b, pos, datos[i].length);
            pos = pos + datos[i].length;
        }
        return b;
    }

    public static boolean borrado(byte[] b) {
        return b[0] == 1;
    }

    // Los bytes de UN campo (sin convertir los demas).
    public static byte[] campo(byte[] b, int campo) {
        int pos = 3;
        for (int i = 0; i < campo; i++) {
            pos = pos + 1 + (b[pos] & 0xFF);
        }
        byte[] r = new byte[b[pos] & 0xFF];
        System.arraycopy(b, pos + 1, r, 0, r.length);
        return r;
    }

    // El registro como texto: campo | campo | ...
    public static String texto(byte[] b, int numCampos) throws Exception {
        String s = "";
        for (int i = 0; i < numCampos; i++) {
            s = s + new String(campo(b, i), "ISO-8859-1");
            if (i < numCampos - 1) {
                s = s + " | ";
            }
        }
        return s;
    }

    // Lee el SIGUIENTE registro de un flujo secuencial. Devuelve null cuando se acaba el archivo.
    public static byte[] leerSiguiente(DataInputStream in) throws IOException {
        int borrado = in.read();
        if (borrado == -1) {
            return null;
        }
        int tamano = in.readUnsignedShort();
        byte[] b = new byte[tamano];
        b[0] = (byte) borrado;
        b[1] = (byte) (tamano >> 8);
        b[2] = (byte) tamano;
        in.readFully(b, 3, tamano - 3);
        return b;
    }

    // Lee UN registro que empieza en la posicion indicada (acceso directo).
    public static byte[] leerEn(RandomAccessFile f, long posicion) throws IOException {
        f.seek(posicion);
        int borrado = f.read();
        int tamano = f.readUnsignedShort();
        byte[] b = new byte[tamano];
        b[0] = (byte) borrado;
        b[1] = (byte) (tamano >> 8);
        b[2] = (byte) tamano;
        f.readFully(b, 3, tamano - 3);
        return b;
    }

    // Forma en que se comparan los valores: sin espacios a los lados y en mayusculas.
    // No cambia la cantidad de letras, asi la clave siempre cabe en el ancho del campo.
    public static byte[] clave(byte[] valor) {
        int ini = 0;
        int fin = valor.length;
        while (ini < fin && (valor[ini] & 0xFF) <= 32) {
            ini++;
        }
        while (fin > ini && (valor[fin - 1] & 0xFF) <= 32) {
            fin--;
        }
        byte[] r = new byte[fin - ini];
        for (int i = 0; i < r.length; i++) {
            int c = valor[ini + i] & 0xFF;
            if ((c >= 'a' && c <= 'z') || (c >= 0xE0 && c <= 0xFE && c != 0xF7)) {
                c = c - 32;
            }
            r[i] = (byte) c;
        }
        return r;
    }
}
