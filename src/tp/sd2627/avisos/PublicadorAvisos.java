package tp.sd2627.avisos;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.net.StandardSocketOptions;
import java.nio.charset.StandardCharsets;

import tp.sd2627.dominio.ICanalAvisos;

/**
 * Envia os avisos por multicast UDP. O Estado mantém o seu bloqueio durante o
 * envio, pelo que uma demora em send() também atrasa outras operações.
 * Uma falha de envio fica registada na consola e a alteração mantém-se.
 */
public final class PublicadorAvisos implements ICanalAvisos, AutoCloseable {

    private final MulticastSocket socket;
    private final InetAddress grupo;
    private final int porto;

    public PublicadorAvisos(String endereco, int porto, String nomeInterface) throws IOException {
        this.grupo = Multicast.grupo(endereco);
        this.porto = porto;
        this.socket = new MulticastSocket();

        socket.setNetworkInterface(Multicast.interfaceDeRede(nomeInterface));
        socket.setTimeToLive(1);   // não passa do primeiro router
        // Para os clientes no mesmo computador também receberem o que se envia.
        socket.setOption(StandardSocketOptions.IP_MULTICAST_LOOP, true);
    }

    @Override
    public void licitacao(int id, int seq, int valor, String licitador, int restante, boolean prolongado) {
        enviar(Aviso.licitacao(id, seq, valor, licitador, restante, prolongado));
    }

    @Override
    public void fecho(int id, int seq, String vencedor, int valor) {
        enviar(Aviso.fecho(id, seq, vencedor, valor));
    }

    @Override
    public void cancelamento(int id, int seq) {
        enviar(Aviso.cancelado(id, seq));
    }

    private void enviar(String aviso) {
        byte[] dados = aviso.getBytes(StandardCharsets.UTF_8);

        try {
            socket.send(new DatagramPacket(dados, dados.length, grupo, porto));
        } catch (IOException e) {
            System.err.println("Aviso nao enviado (" + e.getMessage() + "): " + aviso);
        }
    }

    public String destino() {
        return grupo.getHostAddress() + ":" + porto;
    }

    @Override
    public void close() {
        socket.close();
    }
}
