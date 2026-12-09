package tp.sd2627.cliente;

import java.io.IOException;
import java.io.PrintStream;
import java.net.DatagramPacket;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

import tp.sd2627.avisos.Aviso;
import tp.sd2627.avisos.Multicast;

/**
 * A thread do cliente que recebe os avisos multicast, enquanto a thread principal trata
 * do teclado (o mesmo padrão do ChatClient da aula 2: receção num thread próprio).
 *
 * Simulação de perdas: com {@code descartarCadaN > 0}, deita fora 1 em cada N avisos
 * recebidos, para se ver na demonstração a deteção e a recuperação.
 *
 * O receive() espera no máximo 1 s. Depois de cada aviso, e também quando passa 1 s sem
 * chegar nada, a thread volta a tentar as recuperações de estado que falharam (ver
 * Acompanhamento), que só pede o estado de novo quando já passou a espera entre tentativas.
 *
 * Para terminar, fecha-se o socket ({@link #close}): o receive() bloqueado lança
 * SocketException e o ciclo acaba. A flag volatile cobre o caso de a thread não estar
 * no receive() nesse instante. A thread é daemon: se estiver a meio de um pedido TCP,
 * não impede o cliente de sair.
 */
final class OuvinteAvisos implements Runnable, AutoCloseable {

    /** Quanto tempo o receive() espera por um aviso antes de devolver o controlo. */
    private static final int ESPERA_SEM_AVISOS_MS = 1_000;

    private final MulticastSocket socket;
    private final InetSocketAddress grupo;
    private final NetworkInterface rede;
    private final Acompanhamento acompanhamento;
    private final int descartarCadaN;
    private final PrintStream ecra;

    private volatile boolean aTerminar = false;
    private long recebidos = 0;   // só esta thread lhe mexe

    OuvinteAvisos(String endereco, int porto, String nomeInterface, int descartarCadaN,
                  Acompanhamento acompanhamento, PrintStream ecra) throws IOException {

        this.grupo = new InetSocketAddress(Multicast.grupo(endereco), porto);
        this.rede = Multicast.interfaceDeRede(nomeInterface);
        this.descartarCadaN = descartarCadaN;
        this.acompanhamento = acompanhamento;
        this.ecra = ecra;

        this.socket = new MulticastSocket(porto);

        socket.joinGroup(grupo, rede);
        socket.setSoTimeout(ESPERA_SEM_AVISOS_MS);
    }

    @Override
    public void run() {
        byte[] buffer = new byte[1024];
        try {
            while (!aTerminar) {
                DatagramPacket pacote = new DatagramPacket(buffer, buffer.length);

                try {
                    socket.receive(pacote);

                } catch (SocketTimeoutException e) {
                    // Passou 1 s sem avisos: aproveita-se para voltar a tentar as recuperações
                    // que falharam. A espera é o próprio receive(), não um ciclo a gastar CPU.
                    acompanhamento.tentarRecuperacoesPendentes();
                    continue;
                }
                tratar(new String(pacote.getData(), 0, pacote.getLength(), StandardCharsets.UTF_8));

                // Também depois de cada aviso: se chegarem sempre avisos de outros leilões,
                // o timeout de 1 s nunca dispara e um leilão por recuperar ficava parado.
                // Não pesa: o Acompanhamento só volta a pedir o estado de 2 em 2 s.
                acompanhamento.tentarRecuperacoesPendentes();
            }
        } catch (SocketException e) {
            // close() fechou o socket para desbloquear o receive(): é o fim normal.
        } catch (IOException e) {
            ecra.println("Rececao de avisos parou: " + e.getMessage());
        }
    }

    @Override
    public void close() {
        aTerminar = true;
        try {
            socket.leaveGroup(grupo, rede);
        } catch (IOException e) {
            // o socket fecha-se a seguir de qualquer maneira
        }
        socket.close();
    }

    private void tratar(String linha) {
        recebidos++;

        if (descartarCadaN > 0 && recebidos % descartarCadaN == 0) {
            ecra.println("(simulacao de perda: aviso descartado) " + linha);

            return;
        }
        try {
            acompanhamento.receber(Aviso.ler(linha));
        } catch (IllegalArgumentException e) {
            ecra.println("Aviso mal formado ignorado: " + linha);
        }
    }
}
