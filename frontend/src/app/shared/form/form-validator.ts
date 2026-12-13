import rules from '../../../../../templates/taller-demo/v1/text-rules.json';
import { FormField } from '../../core/api/api.models';

export interface Validation { valid: boolean; value: string | null; code?: string; message?: string }
const point = (value: string) => parseInt(value.slice(2),16);
const inside = (code: number, ranges: string[][]) => ranges.some(([a,b]) => code>=point(a) && code<=point(b));
const spaces = new Set(rules.normalization.spaceCodePoints.map(point));
const segments = new Intl.Segmenter('es',{granularity:'grapheme'});
const rejected = (code:string,message:string):Validation => ({valid:false,value:null,code,message});
export function normalizeValue(value:string):string {
  return [...value.normalize('NFC')].map(c=>spaces.has(c.codePointAt(0)!)?' ':c).join('').replace(/ +/g,' ').replace(/^ | $/g,'');
}
export function graphemeCount(value:string):number { return [...segments.segment(value)].length; }
export function validate(field:FormField,raw:string|null):Validation {
  const id=field.id;
  const choices:Record<string,string>={
    distrito:'Elige Norte, Centro o Sur.',taller:'Elige uno de los tres talleres de la lista.',
    turno:'Elige Mañana o Tarde.',apoyoPreferido:'Elige un apoyo de la lista o usa «Omitir y continuar».',
  };
  const required=id==='nombreCompleto'?'Escribe un nombre inventado.':id==='domicilio'?'Escribe una dirección inventada.'
    :id==='distrito'?'Elige un distrito de prueba.':choices[id];
  if(field.kind!=='TEXT') {
    if(raw===null || (field.required && raw.trim()===''))
      return field.required?rejected('REQUIRED',required):{valid:true,value:null};
    return field.options.some(o=>o.value===raw)?{valid:true,value:raw}:rejected('INVALID_OPTION',choices[id]);
  }
  if(raw===null) return rejected('REQUIRED',required);
  const characters=id==='nombreCompleto'
    ?'Usa letras latinas con sus acentos, espacios, puntos, guiones o apóstrofos; incluye al menos una letra.'
    :'Escribe la dirección en una sola línea con letras latinas y sus acentos, números, espacios y signos de puntuación.';
  if(/[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]/u.test(raw)) return rejected('INVALID_CHARACTERS',characters);
  const value=normalizeValue(raw);
  if(!value) return rejected('REQUIRED',required);
  const rule=rules.fields[id as keyof typeof rules.fields];
  if(!rule) return rejected('UNKNOWN_FIELD','Esta pregunta no pertenece al formulario.');
  const additional=new Set<string>(rule.additionalCharacters);
  let hasLetter=false;
  for(const item of segments.segment(value)) {
    let baseLetter=false,marks=0;
    for(const char of item.segment.normalize('NFD')) {
      const code=char.codePointAt(0)!;
      if(inside(code,rules.latinLetterRanges)) {baseLetter=true;hasLetter=true;}
      else if(inside(code,rules.combiningMarkRanges)) {
        if(!baseLetter || ++marks>rules.maxMarksPerGraphemeNfd) return rejected('INVALID_CHARACTERS',characters);
      } else if(!additional.has(char)) return rejected('INVALID_CHARACTERS',characters);
    }
    for(const char of item.segment) {
      const code=char.codePointAt(0)!;
      if(!inside(code,rules.latinLetterRanges) && !inside(code,rules.combiningMarkRanges) && !additional.has(char))
        return rejected('INVALID_CHARACTERS',characters);
    }
  }
  if('requireAtLeastOneLatinLetter' in rule && rule.requireAtLeastOneLatinLetter && !hasLetter)
    return rejected('INVALID_CHARACTERS',characters);
  const length=graphemeCount(value);
  if(length<rule.minGraphemes || length>rule.maxGraphemes)
    return rejected(length<rule.minGraphemes?'TOO_SHORT':'TOO_LONG',id==='nombreCompleto'
      ?'Usa entre 2 y 80 caracteres para el nombre.':'Usa entre 5 y 140 caracteres para la dirección.');
  return {valid:true,value};
}
