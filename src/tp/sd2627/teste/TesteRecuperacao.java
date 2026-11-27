package tp.sd2627.teste;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;

import tp.sd2627.avisos.Multicast;
import tp.sd2627.demo.Processo;

/**
 * O cliente recupera o estado mesmo quando a própria recuperação falha.
 *
 * O cliente é o verdadeiro, noutro processo. Quem faz de servidor é este teste, para
 * poder falhar de propósito: envia os avisos multicast que quer e, aos pedidos ESTADO,
 * responde, fecha a ligação sem responder ou fica mudo, conforme a fase.
 *
 * Fases e o que se confere:
 *   1. normal: /seguir e o aviso seq=1 aparecem;
 *   2. salto (chega seq=3) com o servidor a fechar as ligações: PERDA e "recuperacao
 *      falhou", uma só vez; os avisos 3 e 4 NÃO aparecem (a lacuna não fica escondida);
 *   3. servidor mudo (aceita e não responde): o tempo-limite acaba e o cliente continua
 *      vivo; chega o aviso 5 durante a espera e também não aparece;
 *   4. o servidor volta: o cliente recupera sozinho, sem mais avisos, e mostra o estado
 *      uma vez; o aviso 6 aparece uma vez;
 *   5. novo salto com a recuperação a falhar; o servidor volta, mas chegam sem parar
 *      avisos de OUTRO leilão (de 250 em 250 ms): o cliente recupera na mesma, sem
 *      depender de 1 s de silêncio na rede;
 *   6. novo salto com o servidor mudo e SAIR logo a seguir: o cliente termina na mesma.
 *
 * Usa portos próprios (TCP 5160, UDP 6160).
 * Correr:  java -cp out tp.sd2627.teste.TesteRecuperacao      (sai com 0 se tudo passou)
 */
public final class TesteRecuperacao {

    private static final int PORTO_TCP = 5160;
    private static final int PORTO_UDP = 6160;

    private static int falhas = 0;

    public static void main(String[] args) throws Exception {
        try (ServidorFalso servidor = new ServidorFalso();
             Processo cliente = Processo.arrancar("cliente", "tp.sd2627.cliente.Cliente",
                     List.of("--porto=" + PORTO_TCP, "--porto-udp=" + PORTO_UDP))) {

            fase("1. normal");
            servidor.responderCom(0);
            cliente.esperarPor("Ligado a", 15_000);
            cliente.escrever("/seguir 1");
            confirmar(cliente.esperarPor("a acompanhar", 5_000), "/seguir mostra o estado inicial");
            servidor.enviarAviso(1);
            confirmar(cliente.esperarPor(aviso(1), 3_000), "o aviso seq=1 aparece");

            fase("2. salto para seq=3; o servidor fecha as ligacoes sem responder");
            servidor.fecharSemResponder();
            servidor.enviarAviso(3);
            confirmar(cliente.esperarPor("PERDA: esperava seq=2 e chegou seq=3", 3_000), "a perda e detetada");
            confirmar(cliente.esperarPor("recuperacao falhou", 3_000), "a falha da recuperacao e dita ao utilizador");
            servidor.enviarAviso(4);
            Thread.sleep(1_000);
            confirmar(cliente.contar(aviso(3)) == 0 && cliente.contar(aviso(4)) == 0,
                    "os avisos 3 e 4 nao aparecem: a lacuna continua por recuperar");

            fase("3. o servidor aceita a ligacao mas nao responde");
            servidor.ficarMudo();
            servidor.enviarAviso(5);
            Thread.sleep(6_000);             // cabem aqui várias tentativas com tempo-limite
            confirmar(cliente.contar(aviso(5)) == 0, "o aviso 5, chegado durante a recuperacao, nao aparece");
            confirmar(cliente.contar("recuperacao falhou") == 1, "a mensagem de falha nao se repete a cada tentativa");
            confirmar(cliente.contar("estado recuperado") == 0, "ainda nada foi dado como recuperado");

            fase("4. o servidor volta; nao chega mais nenhum aviso");
            servidor.responderCom(5);
            confirmar(cliente.esperarPor("estado recuperado (seq=5)", 8_000), "o cliente recupera sozinho");
            servidor.enviarAviso(5);         // um repetido: já está coberto pelo estado
            servidor.enviarAviso(6);
            confirmar(cliente.esperarPor(aviso(6), 3_000), "o aviso seguinte (seq=6) aparece");
            Thread.sleep(500);
            confirmar(cliente.contar("estado recuperado") == 1 && cliente.contar(aviso(6)) == 1
                            && cliente.contar(aviso(3)) + cliente.contar(aviso(4)) + cliente.contar(aviso(5)) == 0,
                    "tudo uma so vez: um estado recuperado, o aviso 6, e nenhum dos cobertos");

            fase("5. salto com a recuperacao a falhar; depois avisos de outro leilao sem parar");
            servidor.fecharSemResponder();
            servidor.enviarAviso(8);
            confirmar(cliente.esperarPor("PERDA: esperava seq=7 e chegou seq=8", 3_000), "a perda e detetada");
            Thread.sleep(500);               // a primeira tentativa falhou; a seguinte só daqui a 2 s
            servidor.responderCom(8);
            boolean recuperou = false;
            for (int i = 0; i < 24 && !recuperou; i++) {   // até 6 s, nunca 1 s sem datagramas
                servidor.enviarAviso(2, 100 + i);
                Thread.sleep(250);
                recuperou = cliente.contar("estado recuperado (seq=8)") == 1;
            }
            confirmar(recuperou, "recupera com avisos de outro leilao sempre a chegar");

            fase("6. novo salto com o servidor mudo, e SAIR logo a seguir");
            servidor.ficarMudo();
            servidor.enviarAviso(10);
            confirmar(cliente.esperarPor("PERDA: esperava seq=9 e chegou seq=10", 3_000), "a nova perda e detetada");
            cliente.escrever("SAIR");
            confirmar(cliente.terminou(4_000), "o cliente termina, apesar da recuperacao a meio");
        }

        System.out.println();
        if (falhas == 0) {
            System.out.println("PASSA: recuperacao perante falhas");
            System.exit(0);
        } else {
            System.out.println("FALHA: " + falhas + " verificacao(oes)");
            System.exit(1);
        }
    }

    /** A linha que o cliente mostra para o aviso de licitação com esta seq. */
    private static String aviso(int seq) {
        return "[leilao 1] LICITACAO id=1 seq=" + seq + " ";
    }

    private static void fase(String texto) {
        System.out.println("--- " + texto);
    }

    private static void confirmar(boolean passou, String descricao) {
        if (!passou) {
            falhas++;
        }
        if (passou) {
            System.out.println("   [ok] " + descricao);
        } else {
            System.out.println("   [FALHOU] " + descricao);
        }
    }

    /**
     * Um servidor de faz-de-conta: aceita ligações TCP e envia avisos multicast, mas só
     * sabe responder a ESTADO (como a fase mandar) e a SAIR.
     */
    private static final class ServidorFalso implements AutoCloseable {

        private enum Modo { RESPONDER, FECHAR, MUDO }

        private final ServerSocket socketTcp = new ServerSocket(PORTO_TCP);
        private final MulticastSocket socketUdp = new MulticastSocket();
        private final InetAddress grupo = Multicast.grupo(Multicast.GRUPO_POR_OMISSAO);

        private volatile Modo modo = Modo.RESPONDER;
        private volatile int seqDoEstado = 0;

        ServidorFalso() throws IOException {
            socketUdp.setNetworkInterface(Multicast.interfaceDeRede(""));
            Thread aceitar = new Thread(this::aceitarLigacoes, "servidor-falso");
            aceitar.setDaemon(true);
            aceitar.start();
        }

        void responderCom(int seq) {
            seqDoEstado = seq;
            modo = Modo.RESPONDER;
        }

        void fecharSemResponder() {
            modo = Modo.FECHAR;
        }

        void ficarMudo() {
            modo = Modo.MUDO;
        }

        void enviarAviso(int seq) throws IOException {
            enviarAviso(1, seq);
        }

        void enviarAviso(int id, int seq) throws IOException {
            String texto = "LICITACAO id=" + id + " seq=" + seq + " valor=" + (100 + seq)
                    + " utilizador=rui restante=600 prolongado=0";
            byte[] dados = texto.getBytes(StandardCharsets.UTF_8);
            socketUdp.send(new DatagramPacket(dados, dados.length, grupo, PORTO_UDP));
        }

        private void aceitarLigacoes() {
            try {
                while (true) {
                    Socket socket = socketTcp.accept();
                    Thread ligacao = new Thread(() -> atender(socket), "ligacao-falsa");
                    ligacao.setDaemon(true);
                    ligacao.start();
                }
            } catch (IOException e) {
                // close() fechou o socket: fim do teste
            }
        }

        private void atender(Socket socket) {
            try (socket;
                 BufferedReader in = new BufferedReader(
                         new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                 Writer out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)) {
                String pedido;
                while ((pedido = in.readLine()) != null) {
                    if (pedido.startsWith("ESTADO ")) {
                        if (modo == Modo.FECHAR) {
                            return;                    // fecha sem responder
                        }
                        if (modo == Modo.MUDO) {
                            continue;                  // lê e não responde; fica à espera
                        }
                        out.write("OK seq=" + seqDoEstado + " id=1 estado=ABERTO melhor=" + (100 + seqDoEstado)
                                + " vencedor=rui criador=ana base=100 incremento=1 licitacoes=" + seqDoEstado
                                + " restante=600 artigo=teste\n");
                    } else {
                        out.write("OK\n");             // SAIR e o resto
                    }
                    out.flush();
                    if (pedido.equals("SAIR")) {
                        return;
                    }
                }
            } catch (IOException e) {
                // o cliente desistiu (tempo-limite) ou saiu
            }
        }

        @Override
        public void close() throws IOException {
            socketTcp.close();
            socketUdp.close();
        }
    }

    private TesteRecuperacao() {
    }
}
