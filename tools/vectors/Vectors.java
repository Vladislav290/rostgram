import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/** Makes rust/tests/sealed.txt with the JDK's own AES and HMAC: run vectors.py, it calls this file. */
public class Vectors {
    static byte[] mac(byte[] key, String label, byte[] salt) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        mac.update(label.getBytes(StandardCharsets.US_ASCII));
        return mac.doFinal(salt);
    }

    public static void main(String[] args) throws Exception {
        Path folder = Path.of(args[0]);
        byte[] key = HexFormat.of().parseHex(Files.readString(folder.resolve("key.txt")).trim());
        byte[] salt = HexFormat.of().parseHex("000102030405060708090a0b0c0d0e0f");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(mac(key, "key", salt), "AES"),
            new GCMParameterSpec(128, Arrays.copyOf(mac(key, "nonce", salt), 12)));
        cipher.updateAAD(salt);
        byte[] sealed = cipher.doFinal("{\"s\":\"1\",\"t\":\"привет\",\"g\":[]}".getBytes(StandardCharsets.UTF_8));
        byte[] all = Arrays.copyOf(salt, 16 + sealed.length);
        System.arraycopy(sealed, 0, all, 16, sealed.length);
        Files.writeString(folder.resolve("sealed.txt"), "\uD83D\uDD10veil1:" + Base64.getEncoder().withoutPadding().encodeToString(all));
    }
}
