package pk.baithak;
import java.io.IOException;
interface AccountVerifier { String verify(String accessToken)throws IOException; }
