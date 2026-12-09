package tp.sd2627.servidor;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import tp.sd2627.dominio.Estado;
import tp.sd2627.dominio.Utilizador;
import tp.sd2627.protocolo.ErroPedido;
import tp.sd2627.protocolo.LeitorLinhas;
import tp.sd2627.protocolo.Protocolo;

/**
 * Atende UMA ligação TCP, numa thread só dela: lê uma linha, calcula a resposta e
 * envia-a, em ciclo, até o cliente fazer SAIR ou desligar.
 *
 * Ordem das verificações em cada comando (Anexo A.3), que é o que este ficheiro garante:
 *   1. SINTAXE    - Protocolo.comando / dividir / dividirCriar
 *   2. SEM_SESSAO ou JA_AUTENTICADO - aqui, porque a sessão pertence a esta ligação
 *   3. VALOR      - Protocolo.numero / validar...
 *   4. o resto (INEXISTENTE, FECHADO, PROPRIO, BAIXA) - no Estado, com o lock
 *
 * A palavra-passe fica só aqui: o Estado recebe apenas o resumo SHA-256.
 */
public class Atendedor implements Runnable {

    private final Socket socket;
    private final Estado estado;

    /** Utilizador com sessão nesta ligação, ou null. Só esta thread lhe mexe. */
    private String sessao = null;

    /** Passa a true depois de um SAIR válido: responde-se OK e fecha-se a ligação. */
    private boolean terminar = false;

    public Atendedor(Socket socket, Estado estado) {
        this.socket = socket;
        this.estado = estado;
    }

    @Override
    public void run() {
        String nome = Thread.currentThread().getName();
        String cliente = String.valueOf(socket.getRemoteSocketAddress());

        try (Socket s = socket;
             BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
             Writer out = new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8)) {

            s.setTcpNoDelay(true);
            System.out.println("[" + nome + "] Cliente ligado: " + cliente);

            // Aceita \n e \r\n, recusa o \r sozinho e não guarda linhas gigantes (A.1).
            LeitorLinhas pedidos = new LeitorLinhas(in);
            String linha;

            while (!terminar && (linha = pedidos.lerLinha()) != null) {
                System.out.println("[" + nome + "] " + cliente + " pediu [" + nomeDoComando(linha) + "]");
                enviar(out, responder(linha));
            }
            System.out.println("[" + nome + "] Cliente desligou: " + cliente);

        } catch (SocketException e) {
            System.out.println("[" + nome + "] Cliente desligou sem SAIR: " + cliente);

        } catch (IOException e) {
            System.err.println("[" + nome + "] Erro na ligacao com " + cliente + ": " + e.getMessage());

        } finally {
            sairDaSessao();
        }
    }

    /** Calcula a resposta a uma linha. Nunca lança: qualquer problema vira uma resposta ERRO. */
    private String responder(String linha) {
        try {
            return tratar(linha);

        } catch (ErroPedido e) {
            return e.resposta();

        } catch (IOException e) {
            System.err.println("Erro no historico: " + e.getMessage());

            return "ERRO INTERNO falha ao gravar";

        } catch (RuntimeException e) {
            System.err.println("Erro inesperado a tratar um pedido: " + e);

            return "ERRO INTERNO falha do servidor";
        }
    }

    private String tratar(String linha) throws ErroPedido, IOException {
        String comando = Protocolo.comando(linha);

        switch (comando) {
            case "REGISTAR":
                return registar(linha);

            case "LOGIN":
                return login(linha);

            case "CRIAR":
                return criar(linha);

            case "LISTAR":
                return listar(linha);
            case "CONSULTAR":
                return consultar(linha);

            case "LICITAR":
                return licitar(linha);

            case "SAIR":
                return sair(linha);

            case "ESTADO":
                return estadoComSequencia(linha);   // extensão nossa

            default:
                throw new ErroPedido("SINTAXE", "comando desconhecido");
        }
    }


    /** REGISTAR <utilizador> <palavra-passe>  —  SINTAXE, VALOR, EXISTE */
    private String registar(String linha) throws ErroPedido, IOException {
        String[] campos = Protocolo.dividir(linha, 3);

        Protocolo.validarUtilizador(campos[1]);
        Protocolo.validarPalavraPasse(campos[2]);

        estado.registar(campos[1], Utilizador.passwordHasher(campos[2]));

        return "OK";
    }

    /** LOGIN <utilizador> <palavra-passe>  —  SINTAXE, JA_AUTENTICADO, CREDENCIAIS */
    private String login(String linha) throws ErroPedido {
        String[] campos = Protocolo.dividir(linha, 3);
        if (sessao != null) {
            throw new ErroPedido("JA_AUTENTICADO", "esta ligacao ja tem sessao iniciada");
        }

        // Sem validar o utilizador nem a palavra-passe: um nome mal formado não existe,
        // e o Anexo A manda responder CREDENCIAIS (não VALOR) a quem não existe.
        estado.entrar(campos[1], Utilizador.passwordHasher(campos[2]));
        sessao = campos[1];

        return "OK";
    }

    /** CRIAR <base> <incremento> <duracao> <artigo>  —  SINTAXE, SEM_SESSAO, VALOR */
    private String criar(String linha) throws ErroPedido, IOException {
        String[] campos = Protocolo.dividirCriar(linha);
        exigirSessao();

        int base = Protocolo.numero(campos[1], 0, Protocolo.MAXIMO_NUMERO);
        int incremento = Protocolo.numero(campos[2], 1, Protocolo.MAXIMO_NUMERO);
        int duracao = Protocolo.numero(campos[3], 1, Protocolo.MAXIMO_DURACAO);

        Protocolo.validarArtigo(campos[4]);

        int id = estado.criar(sessao, base, incremento, duracao, campos[4]);

        return "OK id=" + id;
    }

    /** LISTAR  —  SINTAXE. Resposta multi-linha: "OK <n>" e depois n linhas LEILAO. */
    private String listar(String linha) throws ErroPedido {
        Protocolo.dividir(linha, 1);
        List<String> leiloes = estado.listar();

        StringBuilder resposta = new StringBuilder("OK ").append(leiloes.size());

        for (String leilao : leiloes) {
            resposta.append('\n').append(leilao);
        }

        return resposta.toString();
    }

    /** CONSULTAR <id>  —  SINTAXE, VALOR, INEXISTENTE */
    private String consultar(String linha) throws ErroPedido {
        String[] campos = Protocolo.dividir(linha, 2);
        int id = Protocolo.numero(campos[1], 1, Protocolo.MAXIMO_NUMERO);

        return "OK " + estado.consultar(id);
    }

    /**
     * ESTADO <id>  —  SINTAXE, VALOR, INEXISTENTE (extensão nossa, documentada no relatório).
     * Resposta: "OK seq=<s> <registo>". Não exige sessão, como o CONSULTAR.
     */
    private String estadoComSequencia(String linha) throws ErroPedido {
        String[] campos = Protocolo.dividir(linha, 2);
        int id = Protocolo.numero(campos[1], 1, Protocolo.MAXIMO_NUMERO);

        return "OK " + estado.estadoComSequencia(id);
    }

    /** LICITAR <id> <valor>  —  SINTAXE, SEM_SESSAO, VALOR, INEXISTENTE, FECHADO, PROPRIO, BAIXA */
    private String licitar(String linha) throws ErroPedido, IOException {
        String[] campos = Protocolo.dividir(linha, 3);
        exigirSessao();

        int id = Protocolo.numero(campos[1], 1, Protocolo.MAXIMO_NUMERO);
        int valor = Protocolo.numero(campos[2], 0, Protocolo.MAXIMO_NUMERO);

        int n = estado.licitar(sessao, id, valor);

        return "OK n=" + n;
    }

    /** SAIR  —  SINTAXE. Responde OK, liberta a sessão e o servidor fecha a ligação. */
    private String sair(String linha) throws ErroPedido {
        Protocolo.dividir(linha, 1);
        sairDaSessao();
        terminar = true;

        return "OK";
    }


    private void exigirSessao() throws ErroPedido {
        if (sessao == null) {
            throw new ErroPedido("SEM_SESSAO", "faca LOGIN primeiro");
        }
    }

    /** Sai da sessão, se estiver numa. É chamada no SAIR e no fim da ligação. */
    private void sairDaSessao() {
        if (sessao != null) {
            estado.sair(sessao);
            sessao = null;
        }
    }

    /** Envia uma resposta terminada só por \n (o println usaria \r\n no Windows). */
    private static void enviar(Writer out, String resposta) throws IOException {
        out.write(resposta + "\n");
        out.flush();
    }

    /**
     * O que aparece na consola do servidor para cada pedido: o nome do comando, se for um
     * dos conhecidos, ou "invalido". Nunca um pedaço da linha: uma linha sem espaços
     * ("LOGIN\tana\tsegredo", ou alguém que escreve só a palavra-passe) é toda ela a
     * "primeira palavra", e mostrá-la punha a palavra-passe no registo.
     */
    private static String nomeDoComando(String linha) {
        String comando = Protocolo.primeiraPalavra(linha);

        switch (comando) {
            case "REGISTAR":
            case "LOGIN":
            case "CRIAR":
            case "LISTAR":
            case "CONSULTAR":
            case "LICITAR":
            case "SAIR":
            case "ESTADO":
                return comando;
            default:
                return "invalido";
        }
    }
}
