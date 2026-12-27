export interface TodayCustomer {
  id: string;
  objectKey: string;
  title: string;
}

export interface TodayItem {
  id: string;
  objectKey: string;
  title: string;
  subtitle: string | null;
  // istante ISO oppure data sola 'YYYY-MM-DD'
  at: string | null;
  amount: number | null;
  customer: TodayCustomer | null;
  overdue: boolean;
  canComplete: boolean;
  // stato prima della spunta, per annullarla
  status: string | null;
}

export interface TodayBlock {
  key: string;
  total: number;
  items: TodayItem[];
}

export interface TodayMoney {
  toCollect: number;
  overdue: number;
  overdueCount: number;
  invoicedThisMonth: number;
}

export interface FirstStep {
  key: string;
  done: boolean;
  route: string;
}

export interface TodayResponse {
  date: string;
  greetingName: string | null;
  blocks: TodayBlock[];
  money: TodayMoney | null;
  firstSteps: FirstStep[] | null;
  canCreate: string[];
}
