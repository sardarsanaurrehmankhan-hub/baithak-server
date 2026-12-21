package pk.baithak;
import java.util.*;
class Game {
 int[] b=new int[64]; int turn=1,forced=-1,quiet=0;
 Game(){for(int i=0;i<64;i++)if((i+i/8)%2==1)b[i]=i<24?-1:i>=40?1:0;}
 Game(Game g){b=g.b.clone();turn=g.turn;forced=g.forced;quiet=g.quiet;}
 ArrayList<Integer> moves(){
 ArrayList<Integer> jumps=new ArrayList<>(), steps=new ArrayList<>();
 for(int i=0;i<64;i++)if(b[i]*turn>0&&(forced<0||i==forced)){
 for(int y=-1;y<=1;y+=2)for(int x=-1;x<=1;x+=2){
 if(Math.abs(b[i])==1&&y==turn)continue;
 int j=i+8*y+x,k=j+8*y+x;
 if(j<0||j>=64||i%8+x<0||i%8+x>7)continue;
 if(b[j]==0&&forced<0)steps.add(i*64+j);
 if(b[j]*turn<0&&k>=0&&k<64&&i%8+2*x>=0&&i%8+2*x<8&&b[k]==0)jumps.add(i*64+k);
 }}
 return jumps.isEmpty()?steps:jumps;
 }
 void play(int m){
 int i=m/64,j=m%64;boolean jump=Math.abs(i-j)>9;
 b[j]=b[i];b[i]=0;quiet=jump||Math.abs(b[j])==1?0:quiet+1;
 if(jump)b[(i+j)/2]=0;
 if(Math.abs(b[j])==1&&(j/8==0||j/8==7))b[j]*=2;
 else if(jump){forced=j;if(!moves().isEmpty())return;}
 forced=-1;turn=-turn;
 }
 int score(int d,int a,int z){
 ArrayList<Integer> ms=moves();
 if(ms.isEmpty())return turn*(10000+d);
 if(quiet>=80)return 0;
 if(d==0){int v=0;for(int i=0;i<64;i++)if(b[i]!=0)v-=Integer.signum(b[i])*(Math.abs(b[i])==2?175:100+4*(b[i]>0?7-i/8:i/8));return v;}
 int best=turn*20000;
 for(int m:ms){Game g=new Game(this);g.play(m);int v=g.score(d-1,a,z);
 if(turn<0)a=Math.max(a,best=Math.max(best,v));else z=Math.min(z,best=Math.min(best,v));if(a>=z)break;}
 return best;
 }
 int bot(int level){
 ArrayList<Integer> ms=moves();Collections.shuffle(ms);
 if(level==0)return ms.get(0);
 int best=-30000,r=-1;
 for(int m:ms){Game g=new Game(this);g.play(m);int v=g.score(level==1?2:4,best,30000);if(v>best){best=v;r=m;}}
 return r;
 }
}
