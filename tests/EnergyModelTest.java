import com.caique.energy.EnergyModel;
public class EnergyModelTest {
 public static void main(String[] args) {
  check(EnergyModel.score(8,0,0,0)==95,"rested start");
  check(EnergyModel.score(8,12,15,0)<EnergyModel.score(8,2,0,0),"daily drain");
  check(EnergyModel.score(0,100,100,-12)==5,"lower bound");
  check(EnergyModel.score(10,0,0,8)==100,"upper bound");
  check(EnergyModel.load(65,65,1)==0,"resting load");
  check(EnergyModel.load(125,65,100)==EnergyModel.load(125,65,10),"gap capped");
  check(!EnergyModel.fresh(1000000,1),"stale readings");
  check(!EnergyModel.fresh(1,1000000),"future readings");
  check(!EnergyModel.fresh(100,0),"missing readings");
  check(EnergyModel.estimate(8,7.5,0,0,0,0,4)==EnergyModel.estimate(8,7.5,0,0,0,0)+4,"nap boost");
  try { EnergyModel.score(Double.NaN,0,0,0); throw new AssertionError("NaN"); } catch(IllegalArgumentException expected) {}
  try { EnergyModel.load(Double.NaN,65,1); throw new AssertionError("NaN load"); } catch(IllegalArgumentException expected) {}
  System.out.println("12 model checks passed");
 }
 static void check(boolean value,String message) { if(!value)throw new AssertionError(message); }
}
