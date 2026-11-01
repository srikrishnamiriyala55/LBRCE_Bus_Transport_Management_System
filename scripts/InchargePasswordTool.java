import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
public class InchargePasswordTool {
 public static void main(String[] args){
  String password=System.getenv("BTMS_INCHARGE_PASSWORD");
  if(password==null||password.length()<8)throw new IllegalArgumentException("Password environment variable required");
  BCryptPasswordEncoder encoder=new BCryptPasswordEncoder(12);
  for(int i=0;i<Integer.parseInt(args[0]);i++)System.out.println(encoder.encode(password));
 }
}
