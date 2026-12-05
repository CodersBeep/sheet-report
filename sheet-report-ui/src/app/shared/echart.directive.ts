import { Directive, ElementRef, OnDestroy, effect, inject, input } from '@angular/core';
import * as echarts from 'echarts';

/** Renders an ECharts option into its host element and resizes with the window. */
@Directive({ selector: '[appEchart]', standalone: true })
export class EchartDirective implements OnDestroy {
  readonly option = input.required<echarts.EChartsOption>();
  private readonly el = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  private chart?: echarts.ECharts;
  private readonly onResize = () => this.chart?.resize();

  constructor() {
    window.addEventListener('resize', this.onResize);
    effect(() => {
      const option = this.option();
      this.chart ??= echarts.init(this.el);
      this.chart.setOption(option, true);
    });
  }

  ngOnDestroy(): void {
    window.removeEventListener('resize', this.onResize);
    this.chart?.dispose();
  }
}
