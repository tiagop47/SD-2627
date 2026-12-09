package tp.sd2627.cliente;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.Writer;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import tp.sd2627.avisos.Multicast;
import tp.sd2627.comum.Consola;
import tp.sd2627.comum.Opcoes;

/**
 * O processo cliente: consola para o protocolo do Anexo A e acompanhamento de leilões.
 *
 * Duas threads:
 *   - a principal lê o teclado, envia cada linha ao servidor por TCP e mostra a resposta;
 *   - a OuvinteAvisos recebe os avisos multicast e mostra os dos leilões acompanhados.
 *
 * Linhas começadas por '/' são comandos deste cliente, não vão para o servidor:
 *   /seguir <id>   acompanhar um leilão (mostra o estado atual e os avisos seguintes)
 *   /deixar <id>   deixar de acompanhar
 *   /ajuda         lista os comandos
 * Tudo o resto (REGISTAR, LOGIN, CRIAR, LISTAR, CONSULTAR, LICITAR, SAIR) segue tal e qual.
 *
 * Opções (todas opcionais):
 *   --host=localhost  --porto=5050                servidor TCP
 *   --grupo=239.255.0.1  --porto-udp=6060         avisos (iguais aos do servidor)
 *   --interface=<nome>                            interface dos avisos (por omissão, loopback)
 *   --descartar=N                                 simula perdas: descarta 1 em cada N avisos
 *
 * Compilar (README, secção 1):
 *   javac --release 17 -encoding UTF-8 -d out (Get-ChildItem src -Recurse -Filter *.java).FullName
 * Correr (no Windows, antes, chcp 65001 para os acentos):
 *   java "-Djava.net.preferIPv4Stack=true" -cp out tp.sd2627.cliente.Cliente [opções]
 * Sair: SAIR, ou Ctrl+Z e Enter.
 */
public final class Cliente {

    private static final PrintStream ECRA = Consola.ECRA;

    public static void main(String[] args) {
        try {
            Opcoes opcoes = Opcoes.ler(args);

            String host = opcoes.texto("host", "localhost");
            int porto = opcoes.porto("porto", 5050);

            String grupo = opcoes.texto("grupo", Multicast.GRUPO_POR_OMISSAO);
            int portoUdp = opcoes.porto("porto-udp", Multicast.PORTO_POR_OMISSAO);

            String nomeInterface = opcoes.texto("interface", "");
            int descartar = opcoes.inteiro("descartar", 0, 0, 1000);
            opcoes.recusarDesconhecidas();

            Acompanhamento acompanhamento = new Acompanhamento(new PedidoEstado(host, porto), ECRA);

            try (OuvinteAvisos ouvinte = new OuvinteAvisos(grupo, portoUdp, nomeInterface, descartar, acompanhamento, ECRA)) {

                Thread rececao = new Thread(ouvinte, "avisos");
                rececao.setDaemon(true);   // não impede o programa de terminar
                rececao.start();

                conversar(host, porto, acompanhamento);
            }

        } catch (IllegalArgumentException e) {
            System.err.println("Erro: " + e.getMessage());
            System.exit(2);
        } catch (IOException e) {
            System.err.println("Erro de comunicacao: " + e.getMessage());
            System.exit(1);
        }
    }

    /** O ciclo do teclado: cada linha é um comando local ou um pedido ao servidor. */
    private static void conversar(String host, int porto, Acompanhamento acompanhamento) throws IOException {
        try (Socket socket = new Socket(host, porto);
             Writer paraServidor = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);

             BufferedReader doServidor = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             BufferedReader teclado = Consola.teclado()) {

            socket.setTcpNoDelay(true);
            ECRA.println("Ligado a " + host + ":" + porto + ". /ajuda mostra os comandos.");

            String linha;
            while ((linha = Consola.lerLinha(teclado)) != null) {
                if (linha.startsWith("/")) {
                    comandoLocal(linha, acompanhamento);
                    continue;
                }

                paraServidor.write(linha + "\n");   // sempre \n, nunca o \r\n do Windows
                paraServidor.flush();

                if (!mostrarResposta(linha, doServidor)) {
                    ECRA.println("(o servidor fechou a ligacao)");

                    return;
                }

                if (linha.equals("SAIR")) {
                    return;                         // o servidor respondeu OK e fechou a ligação
                }
            }
        }
    }

    /**
     * Mostra a resposta a um pedido. Todas têm uma linha, exceto a do LISTAR: "OK <n>"
     * seguido de n linhas. Devolve false se o servidor fechou a ligação.
     */
    private static boolean mostrarResposta(String pedido, BufferedReader doServidor) throws IOException {
        String resposta = doServidor.readLine();
        if (resposta == null) {
            return false;
        }

        ECRA.println("srv> " + resposta);

        // A resposta OK ao LISTAR é sempre "OK <n>"; um ERRO tem uma linha só.
        if (pedido.equals("LISTAR") && resposta.startsWith("OK ")) {
            int quantas = Integer.parseInt(resposta.substring("OK ".length()));

            for (int i = 0; i < quantas; i++) {
                String leilao = doServidor.readLine();
                if (leilao == null) {
                    return false;
                }

                ECRA.println("     " + leilao);
            }
        }

        return true;
    }

    private static void comandoLocal(String linha, Acompanhamento acompanhamento) {
        String[] partes = linha.split(" ");

        try {
            switch (partes[0]) {
                case "/seguir":
                    acompanhamento.seguir(Integer.parseInt(partes[1]));
                    break;
                case "/deixar":
                    acompanhamento.deixar(Integer.parseInt(partes[1]));
                    break;

                default:
                    mostrarAjuda();
            }

        } catch (ArrayIndexOutOfBoundsException | NumberFormatException e) {
            ECRA.println("Uso: " + partes[0] + " <id do leilao>");
        }
    }

    /**
     * Mostra o que cada comando espera. Só ajuda quem escreve: o pedido segue para o
     * servidor tal como foi escrito, e é o servidor que o valida (Anexo A).
     */
    private static void mostrarAjuda() {
        ECRA.println("Comandos do servidor (maiusculas, um espaco entre campos):");
        ECRA.println("  REGISTAR <utilizador> <palavra-passe>   utilizador: 3-20 letras, digitos ou _");
        ECRA.println("  LOGIN <utilizador> <palavra-passe>");
        ECRA.println("  CRIAR <base> <incremento> <duracao> <artigo>   duracao em segundos (1-86400)");
        ECRA.println("  LISTAR");
        ECRA.println("  CONSULTAR <id>");
        ECRA.println("  LICITAR <id> <valor>");
        ECRA.println("  SAIR");
        ECRA.println("  CRIAR e LICITAR exigem LOGIN.");
        ECRA.println("Comandos deste cliente:");
        ECRA.println("  /seguir <id>    mostrar os avisos deste leilao");
        ECRA.println("  /deixar <id>    deixar de os mostrar");
        ECRA.println("  /ajuda          esta lista");
    }

    private Cliente() {
    }
}
