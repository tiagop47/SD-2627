package tp.sd2627.demo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import tp.sd2627.comum.Consola;

/**
 * Um utilizador da demonstração (ana, rui...) ligado ao servidor por TCP, que escreve
 * comandos do Anexo A como se estivesse ao teclado. Cada pedido e resposta aparecem no
 * ecrã ("rui> LICITAR 1 105" / "srv> OK n=1").
 */
final class Ator implements AutoCloseable {

    /** Quanto se espera por uma ligação ou por uma resposta do servidor. */
    private static final int ESPERA_MAXIMA_MS = 10_000;

    private final String nome;
    private final Socket socket;
    private final Writer out;
    private final BufferedReader in;

    Ator(String nome, int porto) throws IOException {
        this.nome = nome;
        // Com tempo-limite: um servidor que não responde dá um erro claro na demonstração,
        // em vez de a deixar parada à espera para sempre.
        this.socket = new Socket();

        socket.connect(new InetSocketAddress("localhost", porto), ESPERA_MAXIMA_MS);
        socket.setSoTimeout(ESPERA_MAXIMA_MS);

        this.out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
        this.in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
    }

    /** Envia um pedido e devolve a resposta (no LISTAR, só a primeira linha). */
    String pedir(String pedido) throws IOException {
        Consola.ECRA.println(nome + "> " + semPalavraPasse(pedido));

        out.write(pedido + "\n");
        out.flush();

        String resposta = lerLinha();
        Consola.ECRA.println("srv> " + resposta);
        if (pedido.equals("LISTAR")) {
            mostrarLinhasDoListar(resposta);
        }

        return resposta;
    }

    /** Envia um pedido e confirma que a resposta começa como se espera. */
    String pedir(String pedido, String respostaEsperada) throws IOException {
        String resposta = pedir(pedido);

        Demonstracao.confirmar(resposta.startsWith(respostaEsperada),
                semPalavraPasse(pedido) + " -> " + respostaEsperada + "...");

        return resposta;
    }

    /**
     * O pedido como se mostra no ecrã: em REGISTAR e LOGIN, a palavra-passe (o 3.º campo)
     * aparece como ***. Só muda o que se mostra; ao servidor vai o pedido verdadeiro.
     * É a mesma regra do servidor (B3): a palavra-passe nunca aparece em claro.
     */
    static String semPalavraPasse(String pedido) {
        if (!pedido.startsWith("REGISTAR ") && !pedido.startsWith("LOGIN ")) {
            return pedido;
        }
        int segundoEspaco = pedido.indexOf(' ', pedido.indexOf(' ') + 1);
        if (segundoEspaco == -1) {
            return pedido;   // sem palavra-passe: não há nada a esconder
        }

        return pedido.substring(0, segundoEspaco) + " ***";
    }

    /** REGISTAR (se for preciso) e LOGIN, com uma palavra-passe fixa. */
    Ator entrar(boolean registar) throws IOException {
        if (registar) {
            pedir("REGISTAR " + nome + " segredo", "OK");
        }
        pedir("LOGIN " + nome + " segredo", "OK");

        return this;
    }

    private void mostrarLinhasDoListar(String resposta) throws IOException {
        int quantas = Integer.parseInt(resposta.substring("OK ".length()));
        for (int i = 0; i < quantas; i++) {
            Consola.ECRA.println("     " + lerLinha());
        }
    }

    private String lerLinha() throws IOException {
        String linha = in.readLine();
        if (linha == null) {
            throw new IOException("o servidor fechou a ligacao de " + nome);
        }

        return linha;
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
