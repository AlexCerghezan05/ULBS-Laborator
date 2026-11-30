// Județele în cod ISO 3166-2:RO, cerut de RO_CIUS (D-032), pentru dialogul „Client nou”.
export const COUNTIES: [code: string, name: string][] = [
  ['RO-AB', 'Alba'], ['RO-AR', 'Arad'], ['RO-AG', 'Argeș'], ['RO-BC', 'Bacău'], ['RO-BH', 'Bihor'],
  ['RO-BN', 'Bistrița-Năsăud'], ['RO-BT', 'Botoșani'], ['RO-BR', 'Brăila'], ['RO-BV', 'Brașov'], ['RO-B', 'București'],
  ['RO-BZ', 'Buzău'], ['RO-CL', 'Călărași'], ['RO-CS', 'Caraș-Severin'], ['RO-CJ', 'Cluj'], ['RO-CT', 'Constanța'],
  ['RO-CV', 'Covasna'], ['RO-DB', 'Dâmbovița'], ['RO-DJ', 'Dolj'], ['RO-GL', 'Galați'], ['RO-GR', 'Giurgiu'],
  ['RO-GJ', 'Gorj'], ['RO-HR', 'Harghita'], ['RO-HD', 'Hunedoara'], ['RO-IL', 'Ialomița'], ['RO-IS', 'Iași'],
  ['RO-IF', 'Ilfov'], ['RO-MM', 'Maramureș'], ['RO-MH', 'Mehedinți'], ['RO-MS', 'Mureș'], ['RO-NT', 'Neamț'],
  ['RO-OT', 'Olt'], ['RO-PH', 'Prahova'], ['RO-SJ', 'Sălaj'], ['RO-SM', 'Satu Mare'], ['RO-SB', 'Sibiu'],
  ['RO-SV', 'Suceava'], ['RO-TR', 'Teleorman'], ['RO-TM', 'Timiș'], ['RO-TL', 'Tulcea'], ['RO-VL', 'Vâlcea'],
  ['RO-VS', 'Vaslui'], ['RO-VN', 'Vrancea'],
];

export function countyName(code: string): string {
  return COUNTIES.find(([c]) => c === code)?.[1] ?? code;
}
