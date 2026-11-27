package tp.sd2627.avisos;

import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;

/**
 * Valores e ajudas comuns ao emissor (servidor) e aos recetores (clientes) de avisos.
 *
 * Por omissão usa-se a interface de loopback, como nos exemplos da PL03: a demonstração
 * corre toda no mesmo computador e não depende da rede (o enunciado aceita localhost).
 * Para usar a rede, indica-se o nome da interface com --interface=<nome>.
 */
public final class Multicast {

    /** Grupo e porto por omissão do enunciado. Cada grupo de alunos deve mudar o porto. */
    public static final String GRUPO_POR_OMISSAO = "239.255.0.1";
    public static final int PORTO_POR_OMISSAO = 6060;

    /** O endereço do grupo; recusa um endereço que não seja multicast (224.0.0.0 a 239.255.255.255). */
    public static InetAddress grupo(String endereco) throws IOException {
        InetAddress grupo = InetAddress.getByName(endereco);

        if (!grupo.isMulticastAddress()) {
            throw new IllegalArgumentException(endereco + " não é um endereço multicast");
        }

        return grupo;
    }

    /** A interface de rede com este nome, ou a de loopback se o nome for vazio. */
    public static NetworkInterface interfaceDeRede(String nome) throws SocketException {
        NetworkInterface rede;
        if (nome.isEmpty()) {
            rede = NetworkInterface.getByInetAddress(InetAddress.getLoopbackAddress());
        } else {
            rede = NetworkInterface.getByName(nome);
        }

        if (rede == null) {
            throw new IllegalArgumentException("interface de rede inexistente: " + nome);
        }

        return rede;
    }

    private Multicast() {
    }
}
