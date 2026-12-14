package com.pasoclaro.common.document;
import java.util.List;
public record DocumentProblem(String code,String message,boolean retryable,List<String> actions) {
    public DocumentProblem { actions=List.copyOf(actions); if(actions.isEmpty())throw new IllegalArgumentException("Falta acción recuperable"); }
    @Override public String toString(){return "DocumentProblem[code="+code+"]";}
}
