package tp.sd2627.servidor;

import java.io.IOException;
import java.net.BindException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import tp.sd2627.admin.RegistoAdmin;
import tp.sd2627.avisos.Multicast;
import tp.sd2627.avisos.PublicadorAvisos;
import tp.sd2627.comum.Consola;
import tp.sd2627.comum.Opcoes;
import tp.sd2627.dominio.Estado;
import tp.sd2627.persistencia.FicheiroTexto;
import tp.sd2627.persistencia.IGestorFicheiros;
import tp.sd2627.persistencia.Historico;

/**
 * O processo servidor: monta as peças e aceita ligações TCP.
 *
 * Compilar (README, secção 1):
 *   javac --release 17 -encoding UTF-8 -d out (Get-ChildItem src -Recurse -Filter *.java).FullName
 * Correr:
 *   java "-Djava.net.preferIPv4Stack=true" -cp out tp.sd2627.servidor.Servidor [opções]
 * Parar: Ctrl+C (pára o fecho automático e fecha o registo RMI, o histórico e o socket multicast).
 */
public final class Servidor {

    /** Ligações que podem esperar pelo accept() (ver abrirPortoTcp). */
    private static final int FILA_DE_LIGACOES = 256;

    /** O que se fecha ao terminar (Ctrl+C), pela ordem inversa da abertura. */
    private static final List<AutoCloseable> RECURSOS = Collections.synchronizedList(new ArrayList<>());

    public static void main(String[] args) {
        try {
            Opcoes opcoes = Opcoes.ler(args);
            int porto = opcoes.porto("porto", 5050);

            Path ficheiro = Path.of(opcoes.texto("historico", "historico.txt"));
            String grupo = opcoes.texto("grupo", Multicast.GRUPO_POR_OMISSAO);

            int portoUdp = opcoes.porto("porto-udp", Multicast.PORTO_POR_OMISSAO);
            String nomeInterface = opcoes.texto("interface", "");

            int portoRmi = opcoes.porto("porto-rmi", 5051);

            int antiSniping = opcoes.inteiro("anti-sniping", 30, 0, 86_400);
            opcoes.recusarDesconhecidas();

            try (ServerSocket socketTcp = abrirPortoTcp(porto)) {
                fecharRecursosAoTerminar();

                PublicadorAvisos avisos = new PublicadorAvisos(grupo, portoUdp, nomeInterface);
                RECURSOS.add(avisos);

                IGestorFicheiros ficheiros = new FicheiroTexto(ficheiro);

                RECURSOS.add(ficheiros);

                Estado estado = new Estado(new Historico(ficheiros), avisos, antiSniping);

                RECURSOS.add(new FechoAutomatico(estado));
                RECURSOS.add(new RegistoAdmin(portoRmi, estado));

                System.out.println("Avisos multicast para " + avisos.destino() + ".");
                System.out.println("Administracao RMI no porto " + portoRmi + ".");

                if (antiSniping == 0) {
                    System.out.println("Anti-sniping: desligado.");
                } else {
                    System.out.println("Anti-sniping: " + antiSniping + " s.");
                }

                aceitarLigacoes(socketTcp, estado);
            }

        } catch (IllegalArgumentException e) {
            System.err.println("Erro: " + e.getMessage());
            System.exit(2);

        } catch (NoSuchFileException e) {
            System.err.println("O servidor nao arrancou: a pasta do ficheiro de historico nao existe ("
                    + e.getMessage() + ")");
            System.exit(1);

        } catch (IOException e) {
            System.err.println("O servidor nao arrancou: " + Consola.mensagemCurta(e));
            System.exit(1);
        }
    }

    private static ServerSocket abrirPortoTcp(int porto) throws IOException {
        try {
            // 256 ligações podem esperar pelo accept(). O valor por omissão (50) enchia
            // quando centenas de clientes ligavam no mesmo instante, e os excedentes
            // recebiam "Connection refused" sem o servidor chegar a saber deles.
            return new ServerSocket(porto, FILA_DE_LIGACOES);
        } catch (BindException e) {
            throw new IOException("o porto TCP " + porto + " ja esta a ser usado (ha outro servidor ligado?)");
        }
    }

    /**
     * O ciclo principal. newCachedThreadPool cria uma thread sempre que as outras estão
     * ocupadas: com uma pool fixa pequena, os clientes a mais ficariam à espera.
     */
    private static void aceitarLigacoes(ServerSocket socketTcp, Estado estado) throws IOException {
        ExecutorService atendimento = Executors.newCachedThreadPool();

        try {
            System.out.println("Servidor de leiloes a escuta no porto TCP " + socketTcp.getLocalPort() + ".");

            while (true) {
                Socket socket = socketTcp.accept();
                atendimento.execute(new Atendedor(socket, estado));
            }

        } finally {
            atendimento.shutdownNow();
        }
    }

    /** Com Ctrl+C a JVM corre este gancho, que fecha os recursos pela ordem inversa da abertura. */
    private static void fecharRecursosAoTerminar() {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            for (int i = RECURSOS.size() - 1; i >= 0; i--) {
                try {
                    RECURSOS.get(i).close();
                } catch (Exception e) {
                    System.err.println("Erro a fechar um recurso: " + e.getMessage());
                }
            }
        },
                "fecho-do-servidor"));
    }

    private Servidor() {
    }
}
