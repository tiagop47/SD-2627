package tp.sd2627.demo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

import tp.sd2627.comum.Consola;

/**
 * Um comando por cenário de demonstração (entrega, secção 5 do enunciado):
 *
 *   java -cp out tp.sd2627.demo.Demonstracao <cenario>
 *
 *   reinicio        B7  o servidor cai, fica meia linha no histórico, e o estado é reposto
 *   fecho           I3  fecho automático à hora, com e sem vencedor, e recusa tardia (B6)
 *   parado          I4  o leilão vence com o servidor parado e é fechado ao arrancar
 *   aviso-perdido   I2  um cliente descarta 1 em cada 3 avisos, deteta a perda e recupera
 *   cancelamento    C1  a consola RMI cancela; aviso, recusa seguinte e reposição no arranque
 *   anti-sniping    C2  licitação fora da janela não adia; dentro adia; o fecho usa a hora nova
 *   todos               os seis, um a seguir ao outro
 *
 * Usa os programas verdadeiros, cada um no seu processo: o servidor, clientes que
 * acompanham leilões (a ver os avisos multicast) e a consola RMI. Os utilizadores (ana,
 * rui) escrevem comandos do Anexo A por TCP. Cada passo importante é conferido e aparece
 * com [ok] ou [FALHOU]; no fim sai com 0 se tudo passou.
 *
 * Para não chocar com um servidor já ligado, usa portos próprios (TCP 5150, UDP 6150,
 * RMI 5151) e um ficheiro de histórico temporário novo em cada cenário.
 */
public final class Demonstracao {

    private static final int PORTO_TCP = 5150;
    private static final List<String> PORTOS = List.of("--porto=5150", "--porto-udp=6150", "--porto-rmi=5151");

    private static int verificacoes = 0;
    private static int falhas = 0;

    public static void main(String[] args) throws Exception {
        String cenario = "";

        if (args.length == 1) {
            cenario = args[0];
        }

        switch (cenario) {
            case "reinicio":
                reinicio();
                break;
            case "fecho":
                fecho();
                break;
            case "parado":
                parado();
                break;
            case "aviso-perdido":
                avisoPerdido();
                break;
            case "cancelamento":
                cancelamento();
                break;
            case "anti-sniping":
                antiSniping();
                break;
            case "todos": {
                reinicio();
                fecho();
                parado();
                avisoPerdido();
                cancelamento();
                antiSniping();
                break;
            }

            default: {
                System.err.println("Uso: java -cp out tp.sd2627.demo.Demonstracao <cenario>");
                System.err.println("Cenarios: reinicio, fecho, parado, aviso-perdido, cancelamento, anti-sniping, todos");
                System.exit(2);
            }
        }
        Consola.ECRA.println();
        Consola.ECRA.println("=== " + (verificacoes - falhas) + "/" + verificacoes + " verificacoes passaram ===");
        if (falhas == 0) {
            System.exit(0);
        } else {
            System.exit(1);
        }
    }


    /** B7: o histórico repõe utilizadores, leilões e licitações; a linha cortada não impede o arranque. */
    private static void reinicio() throws Exception {
        titulo("REINICIO (B7)");

        Path historico = historicoNovo();
        Processo servidor = arrancarServidor(historico);

        try (Ator ana = new Ator("ana", PORTO_TCP).entrar(true);
             Ator rui = new Ator("rui", PORTO_TCP).entrar(true)) {
            ana.pedir("CRIAR 100 5 600 Relógio de bolso", "OK id=1");
            rui.pedir("LICITAR 1 105", "OK n=1");
            rui.pedir("LICITAR 1 110", "OK n=2");

        } catch (Exception e) {
            servidor.close();   // se esta fase falhar, o servidor não fica vivo a ocupar os portos
            throw e;
        }

        passo("O servidor cai (processo morto, sem aviso) e fica meia linha no fim do historico.");
        servidor.close();
        Files.writeString(historico, "LIC 1 3 11", StandardCharsets.UTF_8, StandardOpenOption.APPEND);

        servidor = arrancarServidor(historico);

        try (Ator rui = new Ator("rui", PORTO_TCP).entrar(false)) {
            confirmar(servidor.viu("ultima linha estava incompleta"), "a linha cortada foi descartada no arranque");

            rui.pedir("CONSULTAR 1", "OK id=1 estado=ABERTO melhor=110 vencedor=rui criador=ana base=100 incremento=5 licitacoes=2");
            rui.pedir("LICITAR 1 115", "OK n=3");
        } finally {
            servidor.close();
        }
    }

    /** I3 e B6: o servidor fecha sozinho à hora, anuncia o vencedor e recusa licitações tardias. */
    private static void fecho() throws Exception {
        titulo("FECHO AUTOMATICO (I3, B6)");
        // Sem anti-sniping: com N = 30 s, a licitação num leilão de 8 s adiava o fecho (C2).
        try (Processo servidor = arrancarServidor(historicoNovo(), "--anti-sniping=0");

             Ator ana = new Ator("ana", PORTO_TCP).entrar(true);
             Ator rui = new Ator("rui", PORTO_TCP).entrar(true)) {

            long criado = System.currentTimeMillis();

            ana.pedir("CRIAR 100 5 8 Candeeiro", "OK id=1");
            ana.pedir("CRIAR 50 5 8 Livro sem licitacoes", "OK id=2");

            try (Processo observador = acompanhar(1)) {
                observador.escrever("/seguir 2");
                rui.pedir("LICITAR 1 100", "OK n=1");

                passo("Ninguem faz pedidos: o servidor fecha os dois leiloes a hora (8 s depois de criados).");
                confirmar(observador.esperarPor("FECHO id=1 seq=2 vencedor=rui valor=100", 12_000),
                        "aviso de fecho do leilao 1 com o vencedor");

                long atraso = System.currentTimeMillis() - (criado + 8_000);
                // O limite é o do enunciado (I3): até 1 s depois da hora. O valor medido

                confirmar(atraso <= 1_000, "fecho sem pedido de ninguem, cerca de " + atraso + " ms depois da hora (maximo 1000)");
                confirmar(observador.esperarPor("FECHO id=2 seq=1 vencedor=- valor=0", 3_000),
                        "aviso de fecho do leilao 2 sem vencedor");
            }

            rui.pedir("LICITAR 1 200", "ERRO FECHADO");
            rui.pedir("CONSULTAR 1", "OK id=1 estado=FECHADO melhor=100 vencedor=rui");

            confirmar(servidor.viu("Leilao 1 fechou"), "o fecho ficou registado no servidor");
        }
    }

    /** I4: um leilão que vence com o servidor parado é fechado e anunciado no arranque. */
    private static void parado() throws Exception {
        titulo("SERVIDOR PARADO A HORA DE FECHO (I4)");

        Path historico = historicoNovo();
        Processo servidor = arrancarServidor(historico);

        try (Ator ana = new Ator("ana", PORTO_TCP).entrar(true)) {
            ana.pedir("CRIAR 10 1 3 Livro", "OK id=1");
        } catch (Exception e) {
            servidor.close();   // se esta fase falhar, o servidor não fica vivo a ocupar os portos
            throw e;
        }
        passo("O servidor para e a hora de fecho (3 s) passa sem ele. Esperamos 4 s.");
        servidor.close();

        Thread.sleep(4_000);

        servidor = arrancarServidor(historico);
        try (Ator rui = new Ator("rui", PORTO_TCP)) {
            confirmar(servidor.esperarPor("Leilao 1 fechou; vencedor: -", 3_000),
                    "fechado e anunciado logo no arranque");

            rui.pedir("CONSULTAR 1", "OK id=1 estado=FECHADO");
            rui.pedir("ESTADO 1", "OK seq=1 id=1 estado=FECHADO");
        } finally {
            servidor.close();
        }
    }

    /** I2: o cliente perde avisos de propósito, deteta o salto e recupera o estado por TCP. */
    private static void avisoPerdido() throws Exception {
        titulo("AVISO PERDIDO E RECUPERACAO (I1, I2)");
        Processo servidor = arrancarServidor(historicoNovo());

        try (Ator ana = new Ator("ana", PORTO_TCP).entrar(true);
             Ator rui = new Ator("rui", PORTO_TCP).entrar(true)) {

            ana.pedir("CRIAR 100 5 600 Quadro", "OK id=1");

            try (Processo observador = acompanhar(1, "--descartar=3")) {
                passo("O observador descarta 1 em cada 3 avisos. O rui licita 7 vezes.");

                for (int valor = 100; valor <= 130; valor += 5) {
                    rui.pedir("LICITAR 1 " + valor);
                    Thread.sleep(300);   // um aviso de cada vez, para se ver bem
                }

                confirmar(observador.esperarPor("PERDA", 3_000), "o observador detetou a perda pela sequencia");
                confirmar(observador.esperarPor("estado recuperado", 3_000), "e recuperou o estado por TCP");
                confirmar(observador.esperarPor("melhor=130", 3_000), "o estado final tem o melhor valor (130)");
                confirmar(nenhumAvisoRepetido(observador, 7), "nenhum aviso foi mostrado duas vezes");
            }

        } finally {
            servidor.close();
        }
    }

    /** C1: a consola RMI cancela um leilão aberto; aviso, recusa seguinte e reposição no arranque. */
    private static void cancelamento() throws Exception {
        titulo("CANCELAMENTO PELA CONSOLA RMI (C1)");
        Path historico = historicoNovo();
        Processo servidor = arrancarServidor(historico);
        try (Ator ana = new Ator("ana", PORTO_TCP).entrar(true);
             Ator rui = new Ator("rui", PORTO_TCP).entrar(true)) {
            ana.pedir("CRIAR 100 5 600 Escultura", "OK id=1");
            rui.pedir("LICITAR 1 100", "OK n=1");

            try (Processo observador = acompanhar(1);
                 Processo consola = Processo.arrancar("consola", "tp.sd2627.admin.ConsolaAdmin", List.of("--porto-rmi=5151"))) {
                confirmar(consola.esperarPor("Ligado a administracao", 5_000), "a consola ligou-se por RMI");
                consola.escrever("sessoes");
                confirmar(consola.esperarPor("rui", 3_000), "a consola lista os utilizadores com sessao");
                consola.escrever("leiloes");
                confirmar(consola.esperarPor("id=1 estado=ABERTO melhor=100 vencedor=rui", 3_000),
                        "a consola lista os leiloes (o leilao 1 esta aberto)");
                consola.escrever("cancelar 1");
                confirmar(consola.esperarPor("OK: leilao 1 cancelado", 3_000), "cancelamento confirmado");
                consola.escrever("leiloes");
                confirmar(consola.esperarPor("id=1 estado=FECHADO melhor=100 vencedor=-", 3_000),
                        "depois de cancelar, a lista mostra o leilao fechado e sem vencedor");
                confirmar(observador.esperarPor("CANCELADO id=1 seq=2", 3_000), "aviso multicast do cancelamento");
                rui.pedir("LICITAR 1 200", "ERRO FECHADO");
                consola.escrever("cancelar 1");
                confirmar(consola.esperarPor("ERRO FECHADO", 3_000), "nao se cancela um leilao ja fechado");
            }
        } catch (Exception e) {
            servidor.close();   // se esta fase falhar, o servidor não fica vivo a ocupar os portos
            throw e;
        }

        passo("O servidor reinicia: o cancelamento esta no historico.");
        servidor.close();
        servidor = arrancarServidor(historico);
        try (Ator rui = new Ator("rui", PORTO_TCP)) {
            rui.pedir("CONSULTAR 1", "OK id=1 estado=FECHADO melhor=100 vencedor=- criador=ana base=100 incremento=5 licitacoes=1 restante=0");
        } finally {
            servidor.close();
        }
    }

    /** C2: só uma licitação nos últimos N segundos adia o fecho; a hora nova persiste e é respeitada. */
    private static void antiSniping() throws Exception {
        titulo("ANTI-SNIPING (C2), com N = 6 s");

        Path historico = historicoNovo();
        Processo servidor = arrancarServidor(historico, "--anti-sniping=6");

        long criado = System.currentTimeMillis();

        try (Ator ana = new Ator("ana", PORTO_TCP).entrar(true);
             Ator rui = new Ator("rui", PORTO_TCP).entrar(true)) {

            ana.pedir("CRIAR 100 5 9 Bicicleta", "OK id=1");
            passo("Faltam 9 s (mais do que 6): esta licitacao nao adia nada.");

            rui.pedir("LICITAR 1 100", "OK n=1");
            confirmar(restante(rui) >= 8, "restante continua a hora original");

            try (Processo observador = acompanhar(1)) {
                esperarAte(criado + 5_500);
                passo("Faltam menos de 6 s: esta licitacao adia o fecho para agora + 6.");

                rui.pedir("LICITAR 1 105", "OK n=2");

                confirmar(observador.esperarPor("seq=2 valor=105 utilizador=rui restante=6 prolongado=1", 3_000),
                        "o prolongamento foi anunciado no aviso da propria licitacao");
                confirmar(restante(rui) == 6, "CONSULTAR mostra restante=6");

                passo("O servidor reinicia antes da hora nova: a hora nova esta no historico.");

                servidor.close();
                servidor = arrancarServidor(historico, "--anti-sniping=6");

                try (Ator outro = new Ator("rui", PORTO_TCP)) {
                    confirmar(restante(outro) >= 3, "depois do reinicio ainda falta tempo (hora nova reposta)");
                }

                confirmar(observador.esperarPor("FECHO id=1 seq=3 vencedor=rui valor=105", 10_000),
                        "o leilao fechou com o vencedor");
                long fechouAos = System.currentTimeMillis() - criado;

                confirmar(fechouAos > 10_000, "fechou aos " + fechouAos / 1000.0
                        + " s, depois da hora original (9 s): usou a hora nova");
            }
        } finally {
            servidor.close();
        }
    }


    /** Regista o resultado de uma verificação e mostra-o. */
    static void confirmar(boolean passou, String descricao) {
        verificacoes++;
        if (!passou) {
            falhas++;
        }
        if (passou) {
            Consola.ECRA.println("   [ok] " + descricao);
        } else {
            Consola.ECRA.println("   [FALHOU] " + descricao);
        }
    }

    private static Processo arrancarServidor(Path historico) throws Exception {
        return arrancarServidor(historico, null);
    }

    /** O servidor nos portos da demonstração, com este histórico e, se não for null, mais uma opção. */
    private static Processo arrancarServidor(Path historico, String opcaoExtra) throws Exception {
        List<String> argumentos = new ArrayList<>(PORTOS);
        argumentos.add("--historico=" + historico);

        if (opcaoExtra != null) {
            argumentos.add(opcaoExtra);
        }

        Processo servidor = Processo.arrancar("servidor", "tp.sd2627.servidor.Servidor", argumentos);
        if (!servidor.esperarPor("a escuta no porto TCP", 15_000)) {
            servidor.close();
            throw new IllegalStateException("o servidor nao arrancou (o porto " + PORTO_TCP + " esta ocupado?)");
        }

        return servidor;
    }

    /** Um cliente verdadeiro, noutro processo, a acompanhar um leilão (mostra os avisos). */
    private static Processo acompanhar(int id) throws Exception {
        return acompanhar(id, null);
    }

    /** O mesmo, com mais uma opção do cliente se não for null (por exemplo --descartar=3). */
    private static Processo acompanhar(int id, String opcaoExtra) throws Exception {
        List<String> argumentos = new ArrayList<>();
        argumentos.add("--porto=5150");
        argumentos.add("--porto-udp=6150");
        
        if (opcaoExtra != null) {
            argumentos.add(opcaoExtra);
        }

        Processo cliente = Processo.arrancar("observador", "tp.sd2627.cliente.Cliente", argumentos);
        cliente.esperarPor("Ligado a", 15_000);
        cliente.escrever("/seguir " + id);
        cliente.esperarPor("a acompanhar", 5_000);

        return cliente;
    }

    /** O campo restante de um CONSULTAR 1. */
    private static int restante(Ator ator) throws IOException {
        String resposta = ator.pedir("CONSULTAR 1");
        int inicio = resposta.indexOf("restante=") + "restante=".length();

        return Integer.parseInt(resposta.substring(inicio, resposta.indexOf(' ', inicio)));
    }

    /** Confere que nenhum aviso de licitação (seq 1..ultimaSeq) apareceu mais do que uma vez. */
    private static boolean nenhumAvisoRepetido(Processo observador, int ultimaSeq) {
        for (int seq = 1; seq <= ultimaSeq; seq++) {
            if (observador.contar("[leilao 1] LICITACAO id=1 seq=" + seq + " ") > 1) {
                return false;
            }
        }

        return true;
    }

    private static Path historicoNovo() throws IOException {
        Path ficheiro = Files.createTempFile("demo-historico-", ".txt");

        Files.delete(ficheiro);           // o servidor cria-o; começa vazio
        ficheiro.toFile().deleteOnExit();

        return ficheiro;
    }

    private static void esperarAte(long instante) throws InterruptedException {
        long falta = instante - System.currentTimeMillis();
        if (falta > 0) {
            Thread.sleep(falta);
        }
    }

    private static void titulo(String texto) {
        Consola.ECRA.println();
        Consola.ECRA.println("=================== " + texto + " ===================");
    }

    private static void passo(String texto) {
        Consola.ECRA.println("--- " + texto);
    }

    private Demonstracao() {
    }
}
