package tp.sd2627.teste;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import tp.sd2627.dominio.ICanalAvisos;
import tp.sd2627.dominio.Estado;
import tp.sd2627.persistencia.IGestorFicheiros;
import tp.sd2627.persistencia.Historico;
import tp.sd2627.protocolo.ErroPedido;

/**
 * Cancelar ao mesmo tempo que muitos licitam tem de continuar atómico.
 *
 * N threads licitam sem parar no mesmo leilão; a meio, a "consola" cancela-o. No fim
 * confere-se o que o enunciado exige:
 *   1. depois de o cancelamento ser confirmado, nenhuma licitação recebe OK;
 *   2. nenhuma licitação que recebeu OK se perde: licitacoes = número de OK, e os n são
 *      1..k sem buracos;
 *   3. no histórico, todas as LIC estão antes do CAN, e há tantas LIC como OK;
 *   4. o leilão fica FECHADO e sem vencedor.
 *
 * Usa o Estado diretamente (as threads RMI e TCP chamam os mesmos métodos) e um histórico
 * em memória, para conseguir ler as linhas no fim.
 *
 * Correr:  java -cp out tp.sd2627.teste.TesteCancelamento [nThreads]   (por omissão 100)
 */
public final class TesteCancelamento {

    public static void main(String[] args) throws Exception {
        int nThreads;
        if (args.length >= 1) {
            nThreads = Integer.parseInt(args[0]);
        } else {
            nThreads = 100;
        }

        Memoria linhas = new Memoria();
        Estado estado = new Estado(new Historico(linhas), ICanalAvisos.NENHUM, 0);

        int id = estado.criar("dono", 1, 1, 600, "leilao a cancelar");

        AtomicBoolean cancelamentoConfirmado = new AtomicBoolean(false);
        Queue<Integer> numerosAceites = new ConcurrentLinkedQueue<>();
        Queue<String> violacoes = new ConcurrentLinkedQueue<>();

        List<Thread> licitadores = new ArrayList<>();
        for (int i = 0; i < nThreads; i++) {
            String nome = "licitador" + i;
            Thread thread = new Thread(() -> licitarAteFechar(estado, id, nome,
                    cancelamentoConfirmado, numerosAceites, violacoes));
            licitadores.add(thread);
            thread.start();
        }

        Thread.sleep(100);                    // deixa as licitações acumularem
        estado.cancelar(id);                  // o que a consola RMI faz
        cancelamentoConfirmado.set(true);     // a partir daqui a consola tem a confirmação

        for (Thread thread : licitadores) {
            thread.join();
        }

        List<String> problemas = new ArrayList<>(violacoes);
        conferirNumeros(numerosAceites, problemas);
        conferirHistorico(linhas.lerTudo(), numerosAceites.size(), problemas);
        String registo = estado.consultar(id);
        if (!registo.contains("estado=FECHADO") || !registo.contains("vencedor=-")) {
            problemas.add("o leilao devia estar FECHADO sem vencedor: " + registo);
        }

        if (problemas.isEmpty()) {
            System.out.println("PASSA: " + numerosAceites.size() + " licitacoes aceites antes do cancelamento, "
                    + "nenhuma depois, nenhuma perdida (" + nThreads + " threads)");
        } else {
            System.out.println("FALHA: " + problemas.size() + " problema(s):");
            for (String problema : problemas) {
                System.out.println("  " + problema);
            }
            System.exit(1);
        }
    }

    /** Cada licitador lê o mínimo e licita, até o leilão fechar. */
    private static void licitarAteFechar(Estado estado, int id, String nome, AtomicBoolean confirmado,
                                         Queue<Integer> aceites, Queue<String> violacoes) {
        while (true) {
            try {
                int valor = minimo(estado.consultar(id));
                boolean comecouDepoisDaConfirmacao = confirmado.get();
                int n = estado.licitar(nome, id, valor);
                if (comecouDepoisDaConfirmacao) {
                    violacoes.add("licitacao n=" + n + " aceite depois de o cancelamento ser confirmado");
                }
                aceites.add(n);
            } catch (ErroPedido e) {
                if (e.getCodigo().equals("FECHADO")) {
                    return;
                }
                // BAIXA: outro licitou primeiro; volta a ler o mínimo.
            } catch (Exception e) {
                violacoes.add("erro inesperado: " + e);
                return;
            }
        }
    }

    private static void conferirNumeros(Queue<Integer> numeros, List<String> problemas) {
        int total = numeros.size();
        boolean[] visto = new boolean[total + 1];
        for (int n : numeros) {
            if (n < 1 || n > total || visto[n]) {
                problemas.add("n repetido ou fora de 1.." + total + ": " + n);
            } else {
                visto[n] = true;
            }
        }
    }

    private static void conferirHistorico(List<String> linhas, int aceites, List<String> problemas) {
        int licitacoes = 0;
        boolean cancelado = false;
        for (String linha : linhas) {
            if (linha.startsWith("CAN ")) {
                cancelado = true;
            } else if (linha.startsWith("LIC ")) {
                licitacoes++;
                if (cancelado) {
                    problemas.add("linha LIC gravada depois do CAN: " + linha.trim());
                }
            }
        }
        if (licitacoes != aceites) {
            problemas.add("historico tem " + licitacoes + " LIC mas houve " + aceites + " OK");
        }
    }

    /** O mínimo da próxima licitação, calculado a partir do registo do CONSULTAR. */
    private static int minimo(String registo) {
        int melhor = 0;
        int licitacoes = 0;
        for (String campo : registo.split(" ")) {
            if (campo.startsWith("melhor=")) {
                melhor = Integer.parseInt(campo.substring(7));
            } else if (campo.startsWith("licitacoes=")) {
                licitacoes = Integer.parseInt(campo.substring(11));
            }
        }
        if (licitacoes == 0) {
            return 1;
        } else {
            return melhor + 1;
        }
    }

    /** Um histórico em memória: uma implementação do contrato GestorFicheiros sem disco. */
    private static final class Memoria implements IGestorFicheiros {

        private final List<String> linhas = new ArrayList<>();

        @Override
        public synchronized List<String> lerTudo() {
            return new ArrayList<>(linhas);
        }

        @Override
        public synchronized void acrescentar(String linha) {
            linhas.add(linha);
        }

        @Override
        public void close() {
        }
    }

    private TesteCancelamento() {
    }
}
