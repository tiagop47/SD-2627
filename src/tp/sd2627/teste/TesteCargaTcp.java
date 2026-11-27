package tp.sd2627.teste;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

import tp.sd2627.comum.Opcoes;

/**
 * Teste de concorrência por TCP, como o do docente: muitos clientes ao mesmo
 * tempo, só com comandos do Anexo A, contra um servidor já a correr.
 *
 * Cenário A — o mesmo mínimo: N clientes licitam a base no mesmo instante.
 *   Esperado: exatamente um "OK n=1" e N-1 "ERRO BAIXA" (o segundo é avaliado contra o
 *   estado que o primeiro deixou).
 *
 * Cenário B — corrida: N clientes, cada um R vezes, leem o leilão e licitam o mínimo.
 *   Esperado, no fim: licitacoes = total de OK recebidos; os n recebidos são 1..total, sem
 *   buracos nem repetidos; melhor = o maior valor aceite. Nenhuma licitação se perdeu
 *   nem se sobrepôs.
 *
 * Correr (com o servidor ligado):
 *   java -cp out tp.sd2627.teste.TesteCargaTcp --porto=5050 --clientes=50 --rondas=20
 * Sai com 0 se os dois cenários passarem, 1 se algum falhar.
 */
public final class TesteCargaTcp {

    /**
     * Nenhuma espera do teste é infinita: ligar, ler uma resposta e esperar na barreira
     * têm este limite. Um cliente que falhe dá um erro claro em vez de pendurar o teste.
     */
    private static final int ESPERA_MAXIMA_S = 30;

    private static String host;
    private static int porto;

    public static void main(String[] args) throws Exception {
        Opcoes opcoes = Opcoes.ler(args);

        host = opcoes.texto("host", "localhost");
        porto = opcoes.porto("porto", 5050);

        int clientes = opcoes.inteiro("clientes", 50, 2, 1000);
        int rondas = opcoes.inteiro("rondas", 20, 1, 1000);

        opcoes.recusarDesconhecidas();

        String sufixo = String.valueOf(System.currentTimeMillis() % 1_000_000);

        boolean passouA = cenarioMesmoMinimo(clientes, sufixo);
        boolean passouB = cenarioCorrida(clientes, rondas, sufixo);

        if (passouA && passouB) {
            System.exit(0);
        } else {
            System.exit(1);
        }
    }


    private static boolean cenarioMesmoMinimo(int clientes, String sufixo) throws Exception {
        int id = criarLeilao("donoA" + sufixo);
        Queue<String> respostas = new ConcurrentLinkedQueue<>();

        emParalelo(clientes, (i, largada) -> {
            try (Ligacao ligacao = Ligacao.autenticada("a" + i + "_" + sufixo)) {
                largada.await(ESPERA_MAXIMA_S, TimeUnit.SECONDS);
                respostas.add(ligacao.pedir("LICITAR " + id + " 100"));
            }
        });

        int aceites = 0;
        int baixas = 0;
        for (String resposta : respostas) {
            if (resposta.equals("OK n=1")) {
                aceites++;
            } else if (resposta.startsWith("ERRO BAIXA")) {
                baixas++;
            }
        }
        boolean passou = aceites == 1 && baixas == clientes - 1;
        String veredicto;
        if (passou) {
            veredicto = "PASSA";
        } else {
            veredicto = "FALHA";
        }
        System.out.println(veredicto + " cenario A (mesmo minimo): "
                + aceites + " OK n=1 e " + baixas + " BAIXA em " + clientes + " clientes");
        return passou;
    }


    /** Uma licitação aceite: o n recebido e o valor licitado. */
    private record Aceite(int n, int valor) {
    }

    private static boolean cenarioCorrida(int clientes, int rondas, String sufixo) throws Exception {
        int id = criarLeilao("donoB" + sufixo);
        Queue<Aceite> aceites = new ConcurrentLinkedQueue<>();

        emParalelo(clientes, (i, largada) -> {
            try (Ligacao ligacao = Ligacao.autenticada("b" + i + "_" + sufixo)) {
                largada.await(ESPERA_MAXIMA_S, TimeUnit.SECONDS);
                for (int r = 0; r < rondas; r++) {
                    String registo = ligacao.pedir("CONSULTAR " + id);
                    int valor;
                    if (campo(registo, "licitacoes") == 0) {
                        valor = 100;
                    } else {
                        valor = campo(registo, "melhor") + 1;
                    }
                    String resposta = ligacao.pedir("LICITAR " + id + " " + valor);
                    if (resposta.startsWith("OK n=")) {
                        aceites.add(new Aceite(Integer.parseInt(resposta.substring(5)), valor));
                    }
                }
            }
        });

        String fim;
        try (Ligacao ligacao = Ligacao.anonima()) {
            fim = ligacao.pedir("CONSULTAR " + id);
        }
        List<String> problemas = new ArrayList<>();
        int total = aceites.size();
        boolean[] visto = new boolean[total + 1];
        int maiorValor = 0;
        for (Aceite aceite : aceites) {
            if (aceite.n() < 1 || aceite.n() > total || visto[aceite.n()]) {
                problemas.add("n repetido ou fora de 1.." + total + ": " + aceite.n());
            } else {
                visto[aceite.n()] = true;
            }
            maiorValor = Math.max(maiorValor, aceite.valor());
        }
        if (campo(fim, "licitacoes") != total) {
            problemas.add("licitacoes=" + campo(fim, "licitacoes") + " mas houve " + total + " OK");
        }
        if (campo(fim, "melhor") != maiorValor) {
            problemas.add("melhor=" + campo(fim, "melhor") + " mas o maior aceite foi " + maiorValor);
        }

        boolean passou = problemas.isEmpty() && total > 0;
        String veredicto;
        if (passou) {
            veredicto = "PASSA";
        } else {
            veredicto = "FALHA";
        }
        System.out.println(veredicto + " cenario B (corrida): " + total
                + " licitacoes aceites de " + clientes + " clientes x " + rondas + " rondas, n=1.."
                + total + " sem buracos, licitacoes e melhor coerentes");
        for (String problema : problemas) {
            System.out.println("  " + problema);
        }
        return passou;
    }


    private static int criarLeilao(String dono) throws IOException {
        try (Ligacao ligacao = Ligacao.autenticada(dono)) {
            String resposta = ligacao.pedir("CRIAR 100 1 600 teste de carga");

            if (!resposta.startsWith("OK id=")) {
                throw new IOException("CRIAR falhou: " + resposta);
            }

            return Integer.parseInt(resposta.substring(6));
        }
    }

    /** O valor numérico de um campo nome=valor de uma resposta CONSULTAR. */
    private static int campo(String registo, String nome) {
        for (String parte : registo.split(" ")) {
            if (parte.startsWith(nome + "=")) {
                return Integer.parseInt(parte.substring(nome.length() + 1));
            }
        }
        throw new IllegalStateException("resposta sem " + nome + ": " + registo);
    }

    private interface Tarefa {
        void correr(int i, CyclicBarrier largada) throws Exception;
    }

    /** Corre N tarefas em N threads que partem juntas (barreira); falha se alguma lançar. */
    private static void emParalelo(int n, Tarefa tarefa) throws Exception {
        CyclicBarrier largada = new CyclicBarrier(n);
        Queue<Exception> erros = new ConcurrentLinkedQueue<>();
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int numero = i;
            Thread thread = new Thread(() -> {
                try {
                    tarefa.correr(numero, largada);
                } catch (Exception e) {
                    erros.add(e);
                    // Se este cliente falhou antes de chegar à barreira, os outros nunca a
                    // veriam completa. O reset() acorda-os já (BrokenBarrierException).
                    largada.reset();
                }
            });
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) {
            thread.join();
        }
        if (!erros.isEmpty()) {
            throw new IllegalStateException(erros.size() + " cliente(s) falharam: " + erros.peek(), erros.peek());
        }
    }

    /** Uma ligação TCP ao servidor, com pedidos de uma linha e resposta de uma linha. */
    private static final class Ligacao implements AutoCloseable {

        private final Socket socket;
        private final Writer out;
        private final BufferedReader in;

        private Ligacao() throws IOException {
            socket = new Socket();
            socket.connect(new InetSocketAddress(host, porto), ESPERA_MAXIMA_S * 1000);
            socket.setSoTimeout(ESPERA_MAXIMA_S * 1000);
            out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        }

        static Ligacao anonima() throws IOException {
            return new Ligacao();
        }

        /** Regista um utilizador novo (palavra-passe "segredo") e faz LOGIN. */
        static Ligacao autenticada(String utilizador) throws IOException {
            Ligacao ligacao = new Ligacao();
            ligacao.pedir("REGISTAR " + utilizador + " segredo");
            String login = ligacao.pedir("LOGIN " + utilizador + " segredo");
            if (!login.equals("OK")) {
                ligacao.close();
                throw new IOException("LOGIN de " + utilizador + " falhou: " + login);
            }
            return ligacao;
        }

        String pedir(String pedido) throws IOException {
            out.write(pedido + "\n");
            out.flush();
            String resposta = in.readLine();
            if (resposta == null) {
                throw new IOException("o servidor fechou a ligacao");
            }
            return resposta;
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    private TesteCargaTcp() {
    }
}
