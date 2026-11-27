package tp.sd2627.cliente;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/**
 * Pede ao servidor o estado atual de um leilão e a sua sequência: {@code ESTADO <id>}.
 *
 * Abre uma ligação TCP só para este pedido, separada da ligação da consola. Se usasse a
 * mesma, a thread dos avisos e a thread do teclado podiam enviar pedidos ao mesmo tempo e
 * ler a resposta uma da outra. O ESTADO não precisa de sessão, por isso uma ligação nova
 * basta.
 *
 * O TCP também falha: o servidor pode estar em baixo, ou aceitar a ligação e não
 * responder. Por isso há um tempo-limite para ligar e outro para a resposta; sem eles, a
 * thread dos avisos ficava presa para sempre num servidor mudo.
 */
final class PedidoEstado {

    private static final int LIMITE_PARA_LIGAR_MS = 2_000;
    private static final int LIMITE_PARA_RESPONDER_MS = 2_000;

    /** A resposta: a seq do último aviso já incluído e o registo do leilão. */
    record EstadoLeilao(int seq, String registo) {
    }

    private final String host;
    private final int porto;

    PedidoEstado(String host, int porto) {
        this.host = host;
        this.porto = porto;
    }

    /** Lança IOException se a ligação falhar, o tempo acabar ou o servidor responder ERRO. */
    EstadoLeilao pedir(int id) throws IOException {
        try (Socket socket = new Socket()) {

            socket.connect(new InetSocketAddress(host, porto), LIMITE_PARA_LIGAR_MS);
            socket.setSoTimeout(LIMITE_PARA_RESPONDER_MS);   // limite de cada leitura

            Writer out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));

            out.write("ESTADO " + id + "\n");
            out.flush();

            return interpretar(in.readLine());

        } catch (SocketTimeoutException e) {
            throw new IOException("o servidor nao respondeu a tempo");
        }
    }

    private static EstadoLeilao interpretar(String resposta) throws IOException {
        if (resposta == null) {
            throw new IOException("o servidor fechou a ligacao sem responder");
        }

        if (!resposta.startsWith("OK seq=")) {
            throw new IOException("o servidor respondeu: " + resposta);
        }

        String resto = resposta.substring("OK seq=".length());
        int espaco = resto.indexOf(' ');

        return new EstadoLeilao(Integer.parseInt(resto.substring(0, espaco)), resto.substring(espaco + 1));
    }
}
