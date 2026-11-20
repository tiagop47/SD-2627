package tp.sd2627.protocolo;

import java.io.IOException;
import java.io.Reader;

/**
 * Lê os pedidos de uma ligação, uma linha de cada vez, com as regras do Anexo A.1.
 *
 * Porque não se usa BufferedReader.readLine():
 *   1. o readLine também termina a linha num '\r' sozinho, e o A.1 só aceita "\n" e "\r\n"
 *      ("LISTAR\rLISTAR\n" dava duas respostas em vez de uma);
 *   2. o readLine não tem limite: uma linha de 100 MB ficava toda em memória.
 *
 * Regras deste leitor:
 *   - a linha termina em '\n'; um '\r' imediatamente antes do '\n' é retirado;
 *   - um '\r' em qualquer outro sítio fica na linha (e o Protocolo recusa-a);
 *   - guarda no máximo MAXIMO_CARACTERES + 1 caracteres. O resto da linha é lido e
 *     deitado fora, para o pedido seguinte começar no sítio certo. A linha devolvida
 *     tem então mais de 1024 caracteres e o Protocolo responde SINTAXE.
 *
 * Os caracteres contam-se como o Anexo A os conta (code points): um emoji vale 1,
 * embora o Java o guarde em dois char.
 *
 * Um objeto por ligação, usado só pela thread dessa ligação: não precisa de sincronização.
 */
public final class LeitorLinhas {

    private static final int GUARDAR_NO_MAXIMO = Protocolo.MAXIMO_CARACTERES + 1;

    private final Reader entrada;

    // Estado da linha que está a ser lida (recomeça em cada lerLinha).
    private final StringBuilder linha = new StringBuilder();
    private int caracteres;

    /** Convém receber um Reader com buffer (BufferedReader): lê-se um carácter de cada vez. */
    public LeitorLinhas(Reader entrada) {
        this.entrada = entrada;
    }

    /**
     * Devolve a próxima linha, já sem o terminador, ou null se a ligação acabou.
     * Se a ligação acabar a meio de uma linha, devolve o que chegou (como o readLine).
     */
    public String lerLinha() throws IOException {
        linha.setLength(0);
        caracteres = 0;
        boolean leuAlgumCaracter = false;
        boolean crPorDecidir = false;   // vimos um '\r': é fim de linha só se vier '\n' a seguir

        int lido;
        while ((lido = entrada.read()) != -1) {
            leuAlgumCaracter = true;
            char c = (char) lido;

            if (c == '\n') {
                return linha.toString();   // "\n" ou "\r\n": o '\r' por decidir é descartado
            }
            if (crPorDecidir) {
                guardar('\r');             // não veio '\n' a seguir: o '\r' faz parte da linha
            }
            crPorDecidir = (c == '\r');
            if (!crPorDecidir) {
                guardar(c);
            }
        }

        // Fim da ligação.
        if (!leuAlgumCaracter) {
            return null;
        }
        if (crPorDecidir) {
            guardar('\r');
        }
        return linha.toString();
    }

    /** Acrescenta um char à linha, se ainda não se passou do máximo. */
    private void guardar(char c) {
        // A segunda metade de um emoji (low surrogate) não é um carácter novo.
        if (!Character.isLowSurrogate(c)) {
            caracteres++;
        }
        if (caracteres <= GUARDAR_NO_MAXIMO) {
            linha.append(c);
        }
    }
}
