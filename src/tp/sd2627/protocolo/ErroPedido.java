package tp.sd2627.protocolo;

/**
 * Um pedido que tem de ser recusado com uma resposta de erro do Anexo A (A.3).
 *
 * Quem encontra o problema (Protocolo, Atendedor ou Estado) lança esta exceção com o
 * código e o motivo; o Atendedor apanha-a e responde "ERRO <codigo> <motivo>".
 * Assim a resposta de erro é escrita num só sítio e cada verificação é uma linha.
 *
 * Os motivos são para humanos e vão sem acentos, como nos exemplos do Anexo A
 * (as consolas do Windows nem sempre mostram bem UTF-8).
 */
public class ErroPedido extends Exception {

    private static final long serialVersionUID = 1L;

    private final String codigo;

    public ErroPedido(String codigo, String motivo) {
        super(motivo);
        this.codigo = codigo;
    }

    public String getCodigo() {
        return codigo;
    }

    /** A linha de resposta, tal como o Anexo A a define. */
    public String resposta() {
        return "ERRO " + codigo + " " + getMessage();
    }
}
