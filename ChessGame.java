package pk.baithak;
import java.util.*;
/** Orthodox chess. Positive pieces = White, negative = Black. Row 0 is rank 8. */
final class ChessGame {
 static final int P=1,N=2,B=3,R=4,Q=5,K=6;
 static final int WK=1,WQ=2,BK=4,BQ=8;
 static final int PLAY=0,WHITE_WIN=1,BLACK_WIN=2,STALEMATE=3,MATERIAL=4,REPETITION=5,FIFTY=6;
 static final class Move {
  final int from,to,promo;
  Move(int f,int t){this(f,t,0);}
  Move(int f,int t,int p){from=f;to=t;promo=p;}
  public boolean equals(Object o){if(!(o instanceof Move))return false;Move m=(Move)o;return from==m.from&&to==m.to&&promo==m.promo;}
  public int hashCode(){return from*512+to*8+promo;}
  public String toString(){return square(from)+square(to)+(promo==0?"":String.valueOf(" pnbrqk".charAt(promo)));}
 }
 static final class State{
  final int[] b=new int[64];
  int turn=1,castle=15,ep=-1,half=0,full=1;
  State(){}
  State(State s){System.arraycopy(s.b,0,b,0,64);turn=s.turn;castle=s.castle;ep=s.ep;half=s.half;full=s.full;}
 }
 State s;
 final HashMap<String,Integer> repetitions=new HashMap<>();
 final ArrayList<Move> history=new ArrayList<>();
 private ArrayList<Move> cache;
 ChessGame(){this(fromFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"));}
 ChessGame(State state){s=state;record();}
 static String square(int i){return ""+(char)('a'+i%8)+(8-i/8);}
 static int parseSquare(String x){return (8-(x.charAt(1)-'0'))*8+x.charAt(0)-'a';}
 static State fromFen(String fen){
  State s=new State();String[] parts=fen.split(" ");int i=0;for(char c:parts[0].toCharArray()){
   if(c=='/')continue;if(Character.isDigit(c)){i+=c-'0';continue;}
   int n=" pnbrqk".indexOf(Character.toLowerCase(c));s.b[i++]=Character.isUpperCase(c)?n:-n;
  }
  s.turn=parts[1].equals("w")?1:-1;s.castle=0;String c=parts[2];
  if(c.contains("K"))s.castle|=WK;if(c.contains("Q"))s.castle|=WQ;if(c.contains("k"))s.castle|=BK;if(c.contains("q"))s.castle|=BQ;
  s.ep=parts[3].equals("-")?-1:parseSquare(parts[3]);s.half=parts.length>4?Integer.parseInt(parts[4]):0;s.full=parts.length>5?Integer.parseInt(parts[5]):1;return s;
 }
 static boolean inside(int r,int c){return r>=0&&r<8&&c>=0&&c<8;}
 static final int[][] KN={{-2,-1},{-2,1},{-1,-2},{-1,2},{1,-2},{1,2},{2,-1},{2,1}};
 static final int[][] DIR={{-1,-1},{-1,1},{1,-1},{1,1},{-1,0},{1,0},{0,-1},{0,1}};
 static boolean attacked(State s,int i,int by){
  int row=i/8,col=i%8,pr=row+by;
  if(inside(pr,col-1)&&s.b[pr*8+col-1]==by*P)return true;
  if(inside(pr,col+1)&&s.b[pr*8+col+1]==by*P)return true;
  for(int[] d:KN){int r=row+d[0],c=col+d[1];if(inside(r,c)&&s.b[r*8+c]==by*N)return true;}
  for(int j=0;j<8;j++){int[] d=DIR[j];int r=row+d[0],c=col+d[1],dist=1;
   while(inside(r,c)){int p=s.b[r*8+c];if(p!=0){if(p*by>0){int n=Math.abs(p);if(n==Q||j<4&&n==B||j>=4&&n==R||dist==1&&n==K)return true;}break;}r+=d[0];c+=d[1];dist++;}
  }return false;
 }
 static int king(State s,int side){for(int i=0;i<64;i++)if(s.b[i]==side*K)return i;return -1;}
 static boolean check(State s,int side){int k=king(s,side);return k<0||attacked(s,k,-side);}
 static void pawnMove(ArrayList<Move> moves,int i,int t){if(t/8==0||t/8==7){for(int p:new int[]{Q,R,B,N})moves.add(new Move(i,t,p));}else moves.add(new Move(i,t));}
 static void candidate(State s,ArrayList<Move> a,int i,int t){if(s.b[t]*s.turn<=0&&Math.abs(s.b[t])!=K)a.add(new Move(i,t));}
 static ArrayList<Move> pseudo(State s){
  ArrayList<Move> a=new ArrayList<>(48);int side=s.turn;
  for(int i=0;i<64;i++){int p=s.b[i]*side;if(p<=0)continue;int row=i/8,col=i%8;
   if(p==P){int r=row-side;int t=i-8*side;if(inside(r,col)&&s.b[t]==0){pawnMove(a,i,t);int t2=i-16*side;if(row==(side==1?6:1)&&s.b[t2]==0)a.add(new Move(i,t2));}
    for(int dc:new int[]{-1,1})if(inside(r,col+dc)){t=r*8+col+dc;int v=s.b[t]*side;if(v<0&&v!=-K||t==s.ep&&s.b[t]==0&&s.b[t+side*8]==-side*P)pawnMove(a,i,t);}
   }else if(p==N){for(int[] d:KN){int r=row+d[0],c=col+d[1];if(inside(r,c))candidate(s,a,i,r*8+c);}}
   else if(p==K){for(int[] d:DIR){int r=row+d[0],c=col+d[1];if(inside(r,c))candidate(s,a,i,r*8+c);}
    int home=side==1?60:4,ks=side==1?WK:BK,qs=side==1?WQ:BQ;
    if(i==home&&!attacked(s,i,-side)){
     if((s.castle&ks)!=0&&s.b[i+3]==side*R&&s.b[i+1]==0&&s.b[i+2]==0&&!attacked(s,i+1,-side)&&!attacked(s,i+2,-side))a.add(new Move(i,i+2));
     if((s.castle&qs)!=0&&s.b[i-4]==side*R&&s.b[i-1]==0&&s.b[i-2]==0&&s.b[i-3]==0&&!attacked(s,i-1,-side)&&!attacked(s,i-2,-side))a.add(new Move(i,i-2));
    }
   }else{int start=p==R?4:0,end=p==B?4:8;for(int j=start;j<end;j++){int[] d=DIR[j];int r=row+d[0],c=col+d[1];
    while(inside(r,c)){int t=r*8+c;candidate(s,a,i,t);if(s.b[t]!=0)break;r+=d[0];c+=d[1];}
   }}
  }return a;
 }
 static State applied(State s,Move m){
  State q=new State(s);int side=s.turn,p=s.b[m.from],type=Math.abs(p),captured=s.b[m.to];
  q.b[m.from]=0;q.b[m.to]=m.promo==0?p:side*m.promo;q.ep=-1;
  if(type==P){if(m.to==s.ep&&captured==0&&m.from%8!=m.to%8){q.b[m.to+side*8]=0;captured=-side*P;}if(Math.abs(m.to-m.from)==16)q.ep=(m.from+m.to)/2;}
  if(type==K){
   q.castle&=side==1?~(WK|WQ):~(BK|BQ);
   if(m.to-m.from==2){q.b[m.from+3]=0;q.b[m.from+1]=side*R;}
   else if(m.to-m.from==-2){q.b[m.from-4]=0;q.b[m.from-1]=side*R;}
  }
  if(m.from==63||m.to==63)q.castle&=~WK;if(m.from==56||m.to==56)q.castle&=~WQ;
  if(m.from==7||m.to==7)q.castle&=~BK;if(m.from==0||m.to==0)q.castle&=~BQ;
  q.half=type==P||captured!=0?0:s.half+1;q.full=s.full+(side==-1?1:0);q.turn=-side;return q;
 }
 static ArrayList<Move> legal(State s){ArrayList<Move> a=new ArrayList<>();for(Move m:pseudo(s))if(!check(applied(s,m),s.turn))a.add(m);return a;}
 ArrayList<Move> moves(){if(cache==null)cache=legal(s);return new ArrayList<>(cache);}
 boolean play(Move m){if(!moves().contains(m)||status()!=PLAY)return false;history.add(m);s=applied(s,m);cache=null;record();return true;}
 static int effectiveEp(State s){if(s.ep<0)return -1;int row=s.ep/8+s.turn,col=s.ep%8;
  for(int d:new int[]{-1,1})if(inside(row,col+d)&&s.b[row*8+col+d]==s.turn*P){
   Move m=new Move(row*8+col+d,s.ep);if(s.b[s.ep+s.turn*8]==-s.turn*P&&!check(applied(s,m),s.turn))return s.ep;
  }return -1;
 }
 static String key(State s){StringBuilder b=new StringBuilder(69);for(int p:s.b)b.append((char)('a'+p+6));b.append((char)('a'+s.castle)).append(s.turn==1?'w':'b').append((char)(effectiveEp(s)+66));return b.toString();}
 void record(){String k=key(s);repetitions.put(k,repetitions.getOrDefault(k,0)+1);}
 static boolean insufficient(State s){int minors=0,bishops=0,color=-1;
  for(int i=0;i<64;i++){int p=Math.abs(s.b[i]);if(p==0||p==K)continue;if(p==P||p==Q||p==R)return false;minors++;if(p==B){bishops++;int c=(i/8+i%8)&1;if(color<0)color=c;else if(color!=c)color=2;}}
  return minors<=1||minors==bishops&&color<2;
 }
 int status(){if(moves().isEmpty())return check(s,s.turn)?s.turn==1?BLACK_WIN:WHITE_WIN:STALEMATE;if(insufficient(s))return MATERIAL;if(repetitions.getOrDefault(key(s),0)>=3)return REPETITION;if(s.half>=100)return FIFTY;return PLAY;}
 static final int[] VALUE={0,100,320,335,510,950,20000};
 static int evaluation(State s){int score=0,nonPawn=0;for(int p:s.b)if(Math.abs(p)>=N&&Math.abs(p)<=Q)nonPawn+=VALUE[Math.abs(p)];
  for(int i=0;i<64;i++){int p=s.b[i];if(p==0)continue;int side=p>0?1:-1,n=Math.abs(p),row=i/8,col=i%8,rank=side==1?7-row:row;
   int centre=14-(Math.abs(2*col-7)+Math.abs(2*row-7));int v=VALUE[n];
   if(n==P)v+=rank*8+centre*3+(rank>=5?rank*4:0);
   if(n==N)v+=centre*5-28;
   if(n==B)v+=centre*3;
   if(n==R)v+=rank==6?20:0;
   if(n==Q)v+=centre;
   if(n==K)v+=nonPawn>2200?-centre*3+(rank==0&&(col==2||col==6)?28:0):centre*4;
   score+=v*side;
  }return score;
 }
 static int priority(State s,Move m){int capture=Math.abs(s.b[m.to]);if(Math.abs(s.b[m.from])==P&&m.to==s.ep)capture=P;return capture==0?m.promo==0?0:VALUE[m.promo]+1000:10000+VALUE[capture]*8-VALUE[Math.abs(s.b[m.from])]+VALUE[m.promo];}
 static final class Search {
  final long end;long nodes;boolean stop;
  Search(int ms){end=System.nanoTime()+ms*1000000L;}
  int score(State s,int depth,int alpha,int beta,int ply){
   if((++nodes&255)==0&&System.nanoTime()>end){stop=true;return 0;}
   if(insufficient(s)||s.half>=100)return 0;
   ArrayList<Move> legal=legal(s);if(legal.isEmpty())return check(s,s.turn)?-100000+ply:0;
   if(depth<=0)return s.turn*evaluation(s);
   legal.sort((a,b)->Integer.compare(priority(s,b),priority(s,a)));
   int best=-100001;for(Move m:legal){int v=-score(applied(s,m),depth-1,-beta,-alpha,ply+1);if(stop)return 0;if(v>best)best=v;if(v>alpha)alpha=v;if(alpha>=beta)break;}return best;
  }
 }
 static Move bot(State s,int level,Random rng){
  ArrayList<Move> moves=legal(s);if(moves.isEmpty())return null;if(moves.size()==1)return moves.get(0);
  if(level==0){Move best=null;int score=-1000000;for(Move m:moves){State q=applied(s,m);int v=s.turn*evaluation(q)+rng.nextInt(165);if(check(q,q.turn))v+=14;if(v>score){score=v;best=m;}}return best;}
  Search search=new Search(level==1?480:1500);
  moves.sort((a,b)->Integer.compare(priority(s,b),priority(s,a)));
  Move best=moves.get(0);
  for(int depth=1;depth<=(level==1?3:4);depth++){
   Move candidate=best;int value=-100001;
   moves.remove(best);moves.add(0,best);
   for(Move m:moves){int v=-search.score(applied(s,m),depth-1,-100001,-value,1);if(search.stop)break;if(v>value){value=v;candidate=m;}}
   if(search.stop)break;best=candidate;if(value>99000)break;
  }return best;
 }
}
