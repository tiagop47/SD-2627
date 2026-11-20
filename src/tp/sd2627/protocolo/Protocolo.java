package tp.sd2627.protocolo;

/**
 * Divisão e validação do texto dos pedidos, segundo o Anexo A (A.1 e A.2).
 *
 * Só olha para texto: não conhece o Estado nem a ligação. Por isso várias threads
 * podem usá-lo ao mesmo tempo sem proteção nenhuma.
 *
 * Cada método devolve o valor já validado ou lança ErroPedido com o código certo:
 *   SINTAXE - a forma da linha está errada (campos a mais ou a menos, espaços a mais...)
 *   VALOR   - a forma está certa, mas um campo não cumpre as regras de A.2
 */
public final class Protocolo {

    public static final int MAXIMO_CARACTERES = 1024;
    public static final int MAXIMO_NUMERO = 999_999_999;
    public static final int MAXIMO_DURACAO = 86_400;

    private Protocolo() {
        // Só tem métodos static: não faz sentido criar objetos desta classe.
    }

    /** Verifica a linha no seu todo e devolve o nome do comando (a primeira palavra). */
    public static String comando(String linha) throws ErroPedido {
        if (linha.isEmpty()) {
            throw new ErroPedido("SINTAXE", "linha vazia");
        }

        if (tamanho(linha) > MAXIMO_CARACTERES) {
            throw new ErroPedido("SINTAXE", "linha com mais de 1024 caracteres");
        }
        // Uma linha que começa por espaço dá um comando vazio, que é "desconhecido".
        return primeiraPalavra(linha);
    }

    /** O texto até ao primeiro espaço (ou a linha toda, se não tiver espaços). */
    public static String primeiraPalavra(String linha) {
        int espaco = linha.indexOf(' ');
        if (espaco == -1) {
            return linha;
        } else {
            return linha.substring(0, espaco);
        }
    }

    /** Divide a linha em exatamente {@code quantos} campos separados por um só espaço. */
    public static String[] dividir(String linha, int quantos) throws ErroPedido {
        // O -1 é essencial: sem ele, o split apaga os campos vazios do fim
        // e "LISTAR " (com espaço no fim) passaria por "LISTAR".
        String[] campos = linha.split(" ", -1);
        exigirSemVazios(campos, campos.length);

        if (campos.length != quantos) {
            throw new ErroPedido("SINTAXE", "numero de campos errado");
        }
        return campos;
    }

    /**
     * Divide um CRIAR: {@code CRIAR <base> <incremento> <duracao> <artigo>}.
     * Tudo o que vem depois do 4.º espaço é o artigo, com os espaços que tiver.
     */
    public static String[] dividirCriar(String linha) throws ErroPedido {
        // Com limite 5, o split faz no máximo 4 cortes: o 5.º campo fica com o resto da linha.
        String[] campos = linha.split(" ", 5);
        if (campos.length != 5) {
            throw new ErroPedido("SINTAXE", "numero de campos errado");
        }
        // Só os 4 primeiros: um artigo vazio ou com espaço na ponta é VALOR, não SINTAXE.
        exigirSemVazios(campos, 4);
        return campos;
    }

    /**
     * Converte um número do Anexo A: só dígitos, de 1 a 9, entre {@code minimo} e {@code maximo}.
     */
    public static int numero(String texto, int minimo, int maximo) throws ErroPedido {
        if (texto.isEmpty() || texto.length() > 9) {
            throw new ErroPedido("VALOR", "numero invalido");
        }
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);

            if (c < '0' || c > '9') {
                throw new ErroPedido("VALOR", "numero invalido");
            }
        }

        int valor = Integer.parseInt(texto);
        if (valor < minimo || valor > maximo) {
            throw new ErroPedido("VALOR", "numero fora do intervalo");
        }

        return valor;
    }

    /** Utilizador: 3 a 20 caracteres entre A-Z, a-z, 0-9 e _. */
    public static void validarUtilizador(String texto) throws ErroPedido {
        if (texto.length() < 3 || texto.length() > 20) {
            throw new ErroPedido("VALOR", "utilizador tem de ter 3 a 20 caracteres");
        }

        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            boolean permitido = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9') || c == '_';

            if (!permitido) {
                throw new ErroPedido("VALOR", "utilizador so pode ter letras, digitos e _");
            }
        }
    }

    /** Palavra-passe: 1 a 64 caracteres, sem espaços nem caracteres de controlo. */
    public static void validarPalavraPasse(String texto) throws ErroPedido {
        int tamanho = tamanho(texto);

        if (tamanho < 1 || tamanho > 64 || texto.contains(" ") || temControlo(texto)) {
            throw new ErroPedido("VALOR", "palavra-passe invalida");
        }
    }

    /** Artigo: 1 a 60 caracteres, sem controlo, não começa nem acaba em espaço. */
    public static void validarArtigo(String texto) throws ErroPedido {
        int tamanho = tamanho(texto);

        if (tamanho < 1 || tamanho > 60) {
            throw new ErroPedido("VALOR", "artigo tem de ter 1 a 60 caracteres");
        }

        if (texto.startsWith(" ") || texto.endsWith(" ") || temControlo(texto)) {
            throw new ErroPedido("VALOR", "artigo invalido");
        }
    }

    /** Número de caracteres como o Anexo A os conta (length() contaria um emoji como 2). */
    private static int tamanho(String texto) {
        return texto.codePointCount(0, texto.length());
    }

    private static boolean temControlo(String texto) {
        for (int i = 0; i < texto.length(); i++) {

            if (Character.isISOControl(texto.charAt(i))) {
                return true;
            }
        }

        return false;
    }

    private static void exigirSemVazios(String[] campos, int quantos) throws ErroPedido {
        for (int i = 0; i < quantos; i++) {
            if (campos[i].isEmpty()) {
                throw new ErroPedido("SINTAXE", "espacos a mais");
            }
        }
    }
}
